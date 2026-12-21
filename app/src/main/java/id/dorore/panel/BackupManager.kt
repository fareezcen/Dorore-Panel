package id.dorore.panel
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import java.io.IOException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPOutputStream

object BackupManager{
    @Volatile var activeId:String?=null
    @Volatile var message=""
    val cancel=AtomicBoolean(false)
    private val worker=Executors.newSingleThreadExecutor()
    fun busy()=activeId!=null
    fun isBusy(id:String)=activeId==id
    @Synchronized fun start(c:Context,i:Instance,uri:Uri){
        require(activeId==null){"Another backup is running"}
        require(!Runtime.active(i)){"Stop the instance and its services before backup"}
        val app=c.applicationContext
        activeId=i.id;cancel.set(false);message="Preparing backup…"
        try{app.startForegroundService(Intent(app,RuntimeService::class.java))}catch(e:Exception){activeId=null;throw e}
        Runtime.notifyChange()
        worker.execute{
            try{
                val base=Instances.root(app,i).toPath()
                var count=0;var bytes=0L;var skipped=0
                check(Files.isDirectory(base,LinkOption.NOFOLLOW_LINKS))
                val output=app.contentResolver.openOutputStream(uri,"wt")?:error("Cannot open backup destination")
                output.use{raw->GZIPOutputStream(raw.buffered()).use{gzip->TarArchiveOutputStream(gzip).use{tar->
                    tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                    fun add(path:Path,attrs:BasicFileAttributes){
                        if(cancel.get())throw IOException("Backup cancelled")
                        if(path==base)return
                        val name=base.relativize(path).toString()
                        val e=when{
                            attrs.isSymbolicLink->TarArchiveEntry(name,org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK).apply{linkName=Files.readSymbolicLink(path).toString()}
                            attrs.isDirectory->TarArchiveEntry("$name/")
                            attrs.isRegularFile->TarArchiveEntry(name).apply{size=attrs.size()}
                            else->{skipped++;return}
                        }
                        e.mode=Os.lstat(path.toString()).st_mode and 511
                        e.modTime=java.util.Date(attrs.lastModifiedTime().toMillis())
                        tar.putArchiveEntry(e)
                        if(attrs.isRegularFile)Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS).use{input->
                            val buf=ByteArray(65536);var remaining=attrs.size()
                            while(remaining>0){
                                if(cancel.get())throw IOException("Backup cancelled")
                                val n=input.read(buf,0,minOf(buf.size.toLong(),remaining).toInt())
                                if(n<0)throw IOException("File changed during backup")
                                tar.write(buf,0,n);remaining-=n;bytes+=n
                            }
                        }
                        tar.closeArchiveEntry();count++
                        if(count%100==0){message="Backup: $count files · ${bytes/1048576} MiB";Runtime.notifyChange()}
                    }
                    Files.walkFileTree(base,object:SimpleFileVisitor<Path>(){
                        override fun preVisitDirectory(dir:Path,attrs:BasicFileAttributes):FileVisitResult{add(dir,attrs);return FileVisitResult.CONTINUE}
                        override fun visitFile(file:Path,attrs:BasicFileAttributes):FileVisitResult{add(file,attrs);return FileVisitResult.CONTINUE}
                    })
                    tar.finish()
                }}}
                message="Backup complete: $count entries · $skipped special files skipped"
            }catch(e:Exception){message="Backup failed: ${e.message}. Remove any incomplete archive."}
            finally {activeId=null;Runtime.notifyChange();Handler(Looper.getMainLooper()).post{Runtime.idle(app)}}
        }
    }
}
