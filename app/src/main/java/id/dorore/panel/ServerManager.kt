package id.dorore.panel

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class ServiceConfig(val id:String,val instance:String,val name:String,val command:String,val directory:String="/root",
    val restart:Boolean=false,val boot:Boolean=false,val port:Int=0,val lan:Boolean=false,val kind:String="command"){
    fun json()=JSONObject().put("id",id).put("instance",instance).put("name",name).put("command",command)
        .put("directory",directory).put("restart",restart).put("boot",boot).put("port",port).put("lan",lan).put("kind",kind)
    companion object{
        fun read(j:JSONObject)=ServiceConfig(j.getString("id"),j.getString("instance"),j.getString("name"),j.getString("command"),
            j.optString("directory","/root"),j.optBoolean("restart"),j.optBoolean("boot"),j.optInt("port"),j.optBoolean("lan"),j.optString("kind","command"))
    }
}
object ServerManager {
    class Job(val config:ServiceConfig){
        @Volatile var process:java.lang.Process?=null
        @Volatile var state="Starting"
        @Volatile var since=0L
        val stop=AtomicBoolean(false)
        @Volatile var active=true
        private val log=StringBuilder()
        @Synchronized fun append(value:String){log.append(value);if(log.length>65536)log.delete(0,log.length-65536)}
        @Synchronized fun logs()=log.toString()
        fun uptime():String=if(since>0&&active){val seconds=(SystemClock.elapsedRealtime()-since)/1000;"${seconds/3600}h ${seconds/60%60}m ${seconds%60}s"}else "—"
    }
    private val worker=Executors.newCachedThreadPool()
    private val main=Handler(Looper.getMainLooper())
    private val jobs=ConcurrentHashMap<String,Job>()
    private fun folder(c:Context)=File(c.filesDir,"service-config").apply{mkdirs()}
    private fun uuid(s:String)=runCatching{UUID.fromString(s).toString()==s}.getOrDefault(false)
    fun list(c:Context):List<ServiceConfig> = folder(c).listFiles().orEmpty().filter{it.extension=="json"}.mapNotNull{
        runCatching{ServiceConfig.read(JSONObject(it.readText())).also{s->require(uuid(s.id)&&uuid(s.instance)&&it.name=="${s.id}.json")}}.getOrNull()
    }.sortedBy{it.name.lowercase()}
    @Synchronized fun save(c:Context,config:ServiceConfig){
        require(uuid(config.id)&&uuid(config.instance)){"Invalid service identifier"}
        require(config.name.isNotBlank()&&config.name.length<=60)
        require(config.command.isNotBlank()&&config.command.length<=16000&&!config.command.contains('\u0000'))
        require(config.directory.startsWith("/")&&!config.directory.contains('\u0000'))
        require(config.port==0||validPort(config.port))
        require(jobs[config.id]?.active!=true){"Stop service before editing"}
        val dir=folder(c);val tmp=File(dir,"${config.id}.tmp")
        tmp.writeText(config.json().toString());check(tmp.renameTo(File(dir,"${config.id}.json")))
    }
    @Synchronized fun remove(c:Context,id:String){
        require(uuid(id));require(jobs[id]?.active!=true){"Stop service first"}
        File(folder(c),"$id.json").delete();jobs.remove(id)
    }
    fun deleteFor(c:Context,instance:String){list(c).filter{it.instance==instance}.forEach{remove(c,it.id)}}
    fun validPort(p:Int)=ServerPolicy.validPort(p)
    fun activeCount()=jobs.values.count{it.active}
    fun activeFor(instance:String)=jobs.values.count{it.active&&it.config.instance==instance}
    fun job(id:String)=jobs[id]
    fun publicKey(input:String)=ServerPolicy.publicKey(input)
    fun sshCommand(key:String,port:Int,lan:Boolean)=ServerPolicy.sshCommand(key,port,lan)
    fun portFree(port:Int,lan:Boolean):Boolean=runCatching{
        ServerSocket().use{it.reuseAddress=false;it.bind(InetSocketAddress(if(lan)"0.0.0.0" else "127.0.0.1",port))}
        true
    }.getOrDefault(false)
    fun portReachable(port:Int):Boolean=runCatching{
        Socket().use{it.connect(InetSocketAddress("127.0.0.1",port),650)};true
    }.getOrDefault(false)
    @Synchronized fun start(c:Context,config:ServiceConfig){
        val app=c.applicationContext
        val instance=Instances.list(app).firstOrNull{it.id==config.instance}?:error("Instance no longer exists")
        require(!BackupManager.isBusy(instance.id)){"Backup in progress"}
        require(jobs[config.id]?.active!=true){"Service already running"}
        require(activeCount()<12){"Maximum 12 managed services"}
        val job=Job(config);jobs[config.id]=job
        try{app.startForegroundService(Intent(app,RuntimeService::class.java))}catch(e:Exception){job.active=false;job.state="Error";job.append(e.message?:"Foreground service blocked");throw e}
        Runtime.notifyChange()
        worker.execute {
            try {
                var attempt=0
                while(!job.stop.get()){
                    job.state="Starting";Runtime.notifyChange()
                    try{
                        if(config.port>0&&!portFree(config.port,config.lan))throw IllegalStateException("Port ${config.port} already in use")
                        val proc=Runtime.guestCommand(app,instance,config.directory,listOf("/bin/sh","-lc",config.command)).start()
                        job.process=proc;job.since=SystemClock.elapsedRealtime();job.state="Running";Runtime.notifyChange()
                        if(job.stop.get())proc.destroy()
                        proc.inputStream.bufferedReader().use{reader->
                            val buf=CharArray(2048)
                            while(true){val n=reader.read(buf);if(n<0)break;job.append(String(buf,0,n))}
                        }
                        val exit=proc.waitFor();job.append("\n[Process exit $exit]\n")
                        job.state=if(exit==0)"Exited" else "Error ($exit)"
                    }catch(e:Exception){job.append("\n[Error: ${e.message}]\n");job.state="Error"}
                    finally{job.process?.let{if(it.isAlive)it.destroyForcibly()};job.process=null}
                    if(job.stop.get()||!config.restart||attempt>=3)break
                    attempt++;job.state="Retry $attempt/3";Runtime.notifyChange()
                    val delay=attempt*5
                    repeat(delay){if(!job.stop.get())Thread.sleep(1000)}
                }
            }finally{
                if(job.stop.get())job.state="Stopped"
                job.active=false;Runtime.notifyChange();main.post{Runtime.idle(app)}
            }
        }
    }
    fun stop(c:Context,id:String){
        val job=jobs[id]?:return
        if(!job.active)return
        job.stop.set(true);job.state="Stopping";job.process?.destroy();Runtime.notifyChange()
        worker.execute{Thread.sleep(1500);job.process?.let{if(it.isAlive)it.destroyForcibly()}}
    }
    fun stopFor(c:Context,instance:String){jobs.values.filter{it.config.instance==instance&&it.active}.forEach{stop(c,it.config.id)}}
    fun stopAll(c:Context){jobs.values.filter{it.active}.forEach{stop(c,it.config.id)}}
    fun startOnBoot(c:Context){list(c).filter{it.boot}.forEach{runCatching{start(c,it)}}}
}
