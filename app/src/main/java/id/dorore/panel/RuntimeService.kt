package id.dorore.panel

import android.app.*
import android.content.*
import android.os.*
import android.system.Os
import android.system.OsConstants
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executors

object Runtime {
    val sessions = linkedMapOf<String, MutableList<TerminalSession>>()
    var observer:(()->Unit)?=null
    var outputObserver:((TerminalSession)->Unit)?=null
    @Volatile var installing=false
    @Volatile var progress=""
    @Volatile var error=""
    val cancel=AtomicBoolean(false)
    private val executor=Executors.newSingleThreadExecutor()
    private val main=Handler(Looper.getMainLooper())
    fun notifyChange()=main.post { observer?.invoke() }
    fun install(c:Context,name:String,distro:String,ram:Int,storage:Int,uri:android.net.Uri?) {
        if(installing) return
        installing=true; error=""; progress="Preparing…"; cancel.set(false)
        c.startForegroundService(Intent(c,RuntimeService::class.java))
        executor.execute {
            try { Instances.create(c,name,distro,ram,storage,uri,cancel) { progress=it; notifyChange() } }
            catch(e:Exception) { error=e.message ?: e.javaClass.simpleName; progress="Installation failed" }
            finally { if(uri!=null)runCatching{c.contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)};installing=false; notifyChange(); main.post { idle(c) } }
        }
    }
    fun active(i:Instance)=sessions[i.id]?.any { it.pid>0 && it.isRunning }==true
    fun allActive()=sessions.values.flatten().count { it.pid>0 && it.isRunning }
    fun idle(c:Context) { if(!installing && allActive()==0) c.stopService(Intent(c,RuntimeService::class.java)) }
    fun create(c:Context,i:Instance):TerminalSession {
        val libs=File(c.applicationInfo.nativeLibraryDir)
        val proot=File(libs,"libproot.so")
        val loader=File(libs,"libloader.so")
        require(proot.canExecute() && loader.canExecute()) { "Native PRoot runtime missing for ${Instances.abi()}" }
        val root=Instances.root(c,i)
        require(root.isDirectory)
        val tmp=File(c.cacheDir,"proot-${i.id}").apply { mkdirs() }
        val env=mutableListOf("PROOT_TMP_DIR=${tmp.absolutePath}", "PROOT_LOADER=${loader.absolutePath}", "PROOT_NO_SECCOMP=1", "LD_LIBRARY_PATH=${libs.absolutePath}", "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin", "HOME=/root", "USER=root", "LOGNAME=root", "TERM=xterm-256color", "LANG=C.UTF-8", "TMPDIR=/tmp")
        File(libs,"libloader32.so").takeIf { it.exists() }?.let { env.add("PROOT_LOADER_32=${it.absolutePath}") }
        // PRoot command arguments are passed as argv, never interpolated into a shell.
        val args=arrayOf(proot.absolutePath,"--kill-on-exit","-0","-r",root.absolutePath,"-b","/dev","-b","/proc","-w","/root","/bin/sh","-l")
        val app=c.applicationContext
        val client=object:TerminalSessionClient {
            override fun onTextChanged(s:TerminalSession) { outputObserver?.invoke(s) }
            override fun onTitleChanged(s:TerminalSession) {}
            override fun onSessionFinished(s:TerminalSession) { notifyChange(); idle(app) }
            override fun onCopyTextToClipboard(s:TerminalSession,text:String) {
                (app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Terminal",text))
            }
            override fun onPasteTextFromClipboard(s:TerminalSession?) {
                val item=(app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)
                item?.coerceToText(app)?.toString()?.toByteArray()?.let { s?.write(it,0,it.size) }
            }
            override fun onBell(s:TerminalSession) {}
            override fun onColorsChanged(s:TerminalSession) { outputObserver?.invoke(s) }
            override fun onTerminalCursorStateChange(state:Boolean) {}
            override fun setTerminalShellPid(s:TerminalSession,pid:Int) { notifyChange() }
            override fun getTerminalCursorStyle():Int?=null
            override fun logError(tag:String,message:String){ android.util.Log.e(tag,message) }
            override fun logWarn(tag:String,message:String){ android.util.Log.w(tag,message) }
            override fun logInfo(tag:String,message:String){}
            override fun logDebug(tag:String,message:String){}
            override fun logVerbose(tag:String,message:String){}
            override fun logStackTraceWithMessage(tag:String,message:String,e:Exception){ android.util.Log.e(tag,message,e) }
            override fun logStackTrace(tag:String,e:Exception){ android.util.Log.e(tag,"Terminal",e) }
            override fun hasLogLevelDebug()=false
            override fun hasLogLevelVerbose()=false
        }
        val s=TerminalSession(proot.absolutePath,root.absolutePath,args,env.toTypedArray(),2000,client)
        s.mSessionName=i.name
        sessions.getOrPut(i.id){mutableListOf()}.add(s)
        app.startForegroundService(Intent(app,RuntimeService::class.java))
        return s
    }
    fun stop(c:Context,i:Instance){
        val running=sessions[i.id]?.filter { it.pid>0 && it.isRunning }.orEmpty()
        running.forEach { s -> runCatching { Os.kill(s.pid,OsConstants.SIGTERM) } }
        main.postDelayed({ running.filter { it.pid>0 && it.isRunning }.forEach { it.finishIfRunning() }; notifyChange(); idle(c) },1500)
    }
    fun stopAll(c:Context){ cancel.set(true); Instances.list(c).forEach { stop(c,it) }; idle(c) }
}
class RuntimeService:Service(){
    override fun onBind(intent:Intent?)=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val nm=getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("runtime","Linux runtime",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop=PendingIntent.getService(this,1,Intent(this,RuntimeService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        startForeground(1,Notification.Builder(this,"runtime").setSmallIcon(id.dorore.panel.R.drawable.whale).setContentTitle("Dorore Panel").setContentText("Linux runtime / installation").setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null,"Stop server",stop).build()).build())
        if(intent?.action=="stop") Runtime.stopAll(this)
        return START_NOT_STICKY
    }
}
