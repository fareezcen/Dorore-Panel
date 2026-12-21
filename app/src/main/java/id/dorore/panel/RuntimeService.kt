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
        try { c.startForegroundService(Intent(c,RuntimeService::class.java)) } catch(e:Exception) { installing=false;error=e.message?:"Foreground service blocked";notifyChange();return }
        executor.execute {
            try { Instances.create(c,name,distro,ram,storage,uri,cancel) { progress=it; notifyChange() } }
            catch(e:Exception) { error=e.message ?: e.javaClass.simpleName; progress="Installation failed" }
            finally { if(uri!=null)runCatching{c.contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)};installing=false; notifyChange(); main.post { idle(c) } }
        }
    }
    fun active(i:Instance)=sessions[i.id]?.any { it.pid>0 && it.isRunning }==true||ServerManager.activeFor(i.id)>0
    fun allActive()=sessions.values.flatten().count { it.pid>0 && it.isRunning }
    fun idle(c:Context) { if(!installing && allActive()==0 && ServerManager.activeCount()==0 && !BackupManager.busy()) c.stopService(Intent(c,RuntimeService::class.java)) }
    data class GuestCommand(val path:String,val cwd:File,val args:List<String>,val env:List<String>) {
        fun start():java.lang.Process=ProcessBuilder(args).directory(cwd).redirectErrorStream(true).apply{
            environment().clear();env.forEach{v->val idx=v.indexOf('=');environment()[v.substring(0,idx)]=v.substring(idx+1)}
        }.start()
    }
    fun guestCommand(c:Context,i:Instance,workingDir:String,guestArgs:List<String>):GuestCommand {
        require(workingDir.startsWith("/")&&!workingDir.contains('\u0000')){"Working directory must be a guest absolute path"}
        val libs=File(c.applicationInfo.nativeLibraryDir)
        val proot=File(libs,"libproot.so")
        val loader=File(libs,"libloader.so")
        require(proot.canExecute() && loader.canExecute()) { "Native PRoot runtime missing for ${Instances.abi()}" }
        val root=Instances.root(c,i)
        require(root.isDirectory)
        val tmp=File(c.cacheDir,"proot-${i.id}").apply { mkdirs() }
        val env=mutableListOf("PROOT_TMP_DIR=${tmp.absolutePath}", "PROOT_LOADER=${loader.absolutePath}", "PROOT_NO_SECCOMP=1", "LD_LIBRARY_PATH=${libs.absolutePath}", "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin", "HOME=/root", "USER=root", "LOGNAME=root", "TERM=xterm-256color", "LANG=C.UTF-8", "TMPDIR=/tmp")
        File(libs,"libloader32.so").takeIf { it.exists() }?.let { env.add("PROOT_LOADER_32=${it.absolutePath}") }
        val args=listOf(proot.absolutePath,"--kill-on-exit","-0","-r",root.absolutePath,"-b","/dev","-b","/proc","-w",workingDir)+guestArgs
        return GuestCommand(proot.absolutePath,root,args,env)

    }
    fun create(c:Context,i:Instance):TerminalSession {
        check(!BackupManager.isBusy(i.id)){"Backup is in progress"}
        val command=guestCommand(c,i,"/root",listOf("/bin/sh","-l"))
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
        val s=TerminalSession(command.path,command.cwd.absolutePath,command.args.toTypedArray(),command.env.toTypedArray(),2000,client)
        s.mSessionName=i.name
        sessions.getOrPut(i.id){mutableListOf()}.add(s)
        app.startForegroundService(Intent(app,RuntimeService::class.java))
        return s
    }
    fun stop(c:Context,i:Instance){
        ServerManager.stopFor(c,i.id)
        val running=sessions[i.id]?.filter { it.pid>0 && it.isRunning }.orEmpty()
        running.forEach { s -> runCatching { Os.kill(s.pid,OsConstants.SIGTERM) } }
        main.postDelayed({ running.filter { it.pid>0 && it.isRunning }.forEach { it.finishIfRunning() }; notifyChange(); idle(c) },1500)
    }
    fun stopAll(c:Context){ cancel.set(true); BackupManager.cancel.set(true); ServerManager.stopAll(c); Instances.list(c).forEach { stop(c,it) }; idle(c) }
}
class RuntimeService:Service(){
    private val handler=Handler(Looper.getMainLooper())
    private var wake:PowerManager.WakeLock?=null
    private val monitor=object:Runnable {
        override fun run(){
            val prefs=getSharedPreferences("dorore",MODE_PRIVATE)
            val active=Runtime.allActive()>0||ServerManager.activeCount()>0
            if(active&&prefs.getBoolean("keep_awake",false)){
                if(wake?.isHeld!=true){
                    wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Dorore:server").apply{setReferenceCounted(false);acquire(10*60*1000L)}
                }
            }else releaseWake()
            if(active&&prefs.getBoolean("battery_guard",true)){
                val battery=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val temp=battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1)?:-1
                val level=battery?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)?:-1
                val scale=battery?.getIntExtra(BatteryManager.EXTRA_SCALE,100)?:100
                val charging=(battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)?:0)>0
                if(temp>=450 || (!charging&&level>=0&&scale>0&&level*100/scale<=5)){
                    Runtime.error=if(temp>=450)"Battery guard: server stopped at ${temp/10.0} °C" else "Battery guard: low battery"
                    Runtime.stopAll(applicationContext);Runtime.notifyChange();releaseWake()
                }
            }
            if(active)notification()
            handler.postDelayed(this,60000)
        }
    }
    private fun releaseWake(){wake?.let{if(it.isHeld)runCatching{it.release()}};wake=null}
    override fun onBind(intent:Intent?)=null
    private fun notification(){
        val nm=getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("runtime","Linux runtime",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop=PendingIntent.getService(this,1,Intent(this,RuntimeService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val message=when{Runtime.installing->"Installing Linux";BackupManager.busy()->"Exporting backup";else->"${ServerManager.activeCount()} services · ${Runtime.allActive()} terminals"}
        startForeground(1,Notification.Builder(this,"runtime").setSmallIcon(R.drawable.whale).setContentTitle("Dorore Panel").setContentText(message).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(Notification.Action.Builder(null,"Stop server",stop).build()).build())
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        notification();handler.removeCallbacks(monitor);handler.postDelayed(monitor,1000)
        if(intent?.action=="stop") Runtime.stopAll(this)
        if(intent?.action=="boot"){
            if(getSharedPreferences("dorore",MODE_PRIVATE).getBoolean("boot_enabled",false))ServerManager.startOnBoot(applicationContext)
            Runtime.idle(this)
        }
        return START_NOT_STICKY
    }
    override fun onDestroy(){handler.removeCallbacks(monitor);releaseWake();super.onDestroy()}
}
class BootReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action==Intent.ACTION_BOOT_COMPLETED&&context.getSharedPreferences("dorore",Context.MODE_PRIVATE).getBoolean("boot_enabled",false))
            runCatching{context.startForegroundService(Intent(context,RuntimeService::class.java).setAction("boot"))}
    }
}
