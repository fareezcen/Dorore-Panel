package id.dorore.panel

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import org.json.JSONObject
import java.io.*
import java.net.URL
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection

data class Instance(val id:String, val name:String, val distro:String, val ram:Int, val storage:Int) {
    fun json() = JSONObject().put("id",id).put("name",name).put("distro",distro).put("ram",ram).put("storageMiB",storage)
}
object Instances {
    fun dir(c:Context) = File(c.filesDir,"instances").apply { mkdirs() }
    fun root(c:Context,i:Instance) = File(File(dir(c), i.id),"rootfs")
    fun list(c:Context):List<Instance> = dir(c).listFiles()?.mapNotNull { folder ->
        runCatching {
            val j=JSONObject(File(folder,"instance.json").readText())
            require(j.getString("id")==folder.name)
            Instance(folder.name,j.getString("name"),j.getString("distro"),j.getInt("ram"),if(j.has("storageMiB"))j.getInt("storageMiB") else j.getInt("storage")*1024)
        }.getOrNull()
    }?.sortedBy { it.name.lowercase() } ?: emptyList()
    fun save(c:Context,i:Instance) {
        val d=File(dir(c),i.id)
        require(d.isDirectory)
        val tmp=File(d,"instance.tmp")
        tmp.writeText(i.json().toString())
        check(tmp.renameTo(File(d,"instance.json")))
    }
    fun delete(c:Context,i:Instance) = remove(File(dir(c),i.id))
    fun remove(f:File) {
        if(!Files.exists(f.toPath(),LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(f.toPath(),object:SimpleFileVisitor<Path>() {
            override fun visitFile(file:Path, attrs:BasicFileAttributes):FileVisitResult {
                Files.delete(file); return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(dir:Path, exc:IOException?):FileVisitResult {
                if(exc!=null) throw exc
                Files.delete(dir); return FileVisitResult.CONTINUE
            }
        })
    }
    fun abi():String = if(Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS.first() else Build.SUPPORTED_32_BIT_ABIS.first()
    fun alpineArch() = when(abi()) { "arm64-v8a"->"aarch64"; "armeabi-v7a"->"armv7"; "x86_64"->"x86_64"; "x86"->"x86"; else->error("Unsupported ABI") }
    fun alpineUrl():String {
        val arch=alpineArch()
        return "https://dl-cdn.alpinelinux.org/alpine/v3.22/releases/$arch/alpine-minirootfs-3.22.0-$arch.tar.gz"
    }
    fun create(c:Context,name:String,distro:String,ram:Int,storage:Int,uri:Uri?,cancel:AtomicBoolean,progress:(String)->Unit):Instance {
        val i=Instance(UUID.randomUUID().toString(),name,distro,ram,storage)
        val d=File(dir(c),i.id).apply { mkdirs() }
        val archive=File(d,"download.tar")
        val root=root(c,i).apply { mkdirs() }
        val budget=storage.toLong()*1024*1024
        try {
            fun checkCancel(){ if(cancel.get()) throw IOException("Installation cancelled") }
            val image=if(uri==null)DistroCatalog.images(abi()).firstOrNull{it.name==distro}?:error("Unsupported distro for this ABI") else null
            var expected:String?=image?.sha256
            if(image!=null&&expected==null){
                progress("Checking upstream checksum…")
                expected=connection(image.url+".sha256").let { conn ->
                    try { conn.inputStream.bufferedReader().use { it.readLine().substringBefore(" ").trim() } }
                    finally { conn.disconnect() }
                }
            }
            if(image!=null)require(expected?.matches(Regex("[a-fA-F0-9]{64}"))==true) { "Invalid checksum metadata" }
            val digest=MessageDigest.getInstance("SHA-256")
            val connection=image?.let{connection(it.url)}
            try {
                val source=connection?.inputStream ?: try { c.contentResolver.openInputStream(uri!!) ?: error("Cannot open selected file") } catch(e:SecurityException){throw IOException("File permission expired. Select the rootfs again.",e)}
                val total=connection?.contentLengthLong ?: -1L
                var bytes=0L; var last=0L; val start=System.nanoTime()
                source.use { input -> archive.outputStream().buffered().use { out ->
                    val buffer=ByteArray(65536)
                    while(true) {
                        checkCancel(); val n=input.read(buffer); if(n<0) break
                        bytes+=n; require(bytes<=budget) { "Archive exceeds the ${StorageBudget.label(storage)} budget. Choose a larger budget." }
                        if(d.usableSpace<16L*1024*1024) throw IOException("Device storage is too low. Free up space and retry.")
                        digest.update(buffer,0,n); out.write(buffer,0,n)
                        if(bytes-last>=262144) {
                            last=bytes
                            val mib=bytes/1048576.0
                            val rate=mib/((System.nanoTime()-start)/1e9).coerceAtLeast(.1)
                            progress("Receiving %.1f MiB%s · %.1f MiB/s".format(mib,if(total>0) " / %.1f MiB".format(total/1048576.0) else "",rate))
                        }
                    }
                } }
            } finally { connection?.disconnect() }
            val actual=digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            if(expected!=null) require(actual.equals(expected,true)) { "SHA-256 mismatch" }
            progress(if(expected!=null) "Checksum verified. Extracting…" else "Imported archive. SHA-256: ${actual.take(12)}… (not independently verified)")
            extract(archive,root,budget,cancel,progress)
            // Some exports wrap the whole root filesystem in one real top-level folder.
            val base=root.toPath().toAbsolutePath()
            fun hasShell():Boolean=runCatching{Files.isRegularFile(resolveGuest(base,base.resolve("bin/sh")),LinkOption.NOFOLLOW_LINKS)}.getOrDefault(false)
            if(!hasShell()){
                val children=root.listFiles().orEmpty()
                val wrapper=children.singleOrNull()?.toPath()
                if(wrapper!=null&&Files.isDirectory(wrapper,LinkOption.NOFOLLOW_LINKS)){
                    Files.newDirectoryStream(wrapper).use{items->for(child in items)Files.move(child,base.resolve(child.fileName))}
                    Files.delete(wrapper)
                }
            }
            require(hasShell()) { "Selected archive is not a complete Linux rootfs: /bin/sh missing." }
            val shell=resolveGuest(base,base.resolve("bin/sh"))
            verifyElfArchitecture(shell)
            val etc=File(root,"etc").toPath()
            require(Files.isDirectory(etc,LinkOption.NOFOLLOW_LINKS)) { "Missing safe /etc" }
            val dns=etc.resolve("resolv.conf")
            if(Files.isSymbolicLink(dns))Files.delete(dns)
            if(!Files.exists(dns,LinkOption.NOFOLLOW_LINKS)||Files.size(dns)==0L) Files.write(dns,"nameserver 1.1.1.1\nnameserver 9.9.9.9\n".toByteArray(),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING)
            listOf("tmp","root","proc","dev").forEach { val p=root.toPath().resolve(it); if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(p) }
            archive.delete()
            checkCancel(); save(c,i); progress("Installation complete")
            return i
        } catch(e:Exception) { runCatching { remove(d) }; throw e }
    }
    private fun connection(url:String):HttpsURLConnection {
        var current=URL(url)
        repeat(6){
            require(current.protocol=="https"){"Only HTTPS rootfs downloads are permitted"}
            val conn=current.openConnection() as HttpsURLConnection
            conn.connectTimeout=15000;conn.readTimeout=30000;conn.instanceFollowRedirects=false
            conn.setRequestProperty("User-Agent","Dorore-Panel/0.2")
            val code=conn.responseCode
            if(code==200)return conn
            val location=conn.getHeaderField("Location");conn.disconnect()
            if(code !in 300..399||location==null)throw IOException("Rootfs server HTTP $code")
            current=URL(current,location)
        }
        throw IOException("Too many rootfs redirects")
    }
    fun safePath(base:Path,name:String):Path {
        require(!name.startsWith("/") && !name.contains('\u0000') && !name.split('/').contains("..")) { "Unsafe archive path" }
        val p=base.resolve(name).normalize()
        require(p.startsWith(base)) { "Archive path escapes root" }
        return p
    }
    // Resolve a guest path without ever interpreting absolute symlinks on the Android host.
    fun resolveGuest(base:Path,path:Path):Path {
        require(path.startsWith(base))
        val remaining=java.util.ArrayDeque<String>()
        base.relativize(path).forEach{remaining.add(it.toString())}
        var current=base
        var links=0
        while(remaining.isNotEmpty()){
            val component=remaining.removeFirst()
            when(component){
                "", "." -> continue
                ".." -> { require(current!=base){"Guest symlink escapes root"};current=current.parent;continue }
            }
            val next=current.resolve(component)
            if(Files.isSymbolicLink(next)){
                require(++links<=40){"Too many guest symlinks"}
                val target=Files.readSymbolicLink(next)
                if(target.isAbsolute)current=base
                val parts=target.map{it.toString()}
                for(p in parts.asReversed())remaining.addFirst(p)
            }else{
                current=next
                if(remaining.isNotEmpty()&&Files.exists(current,LinkOption.NOFOLLOW_LINKS))
                    require(Files.isDirectory(current,LinkOption.NOFOLLOW_LINKS)){"Guest path is not a directory"}
            }
        }
        return current
    }
    private fun verifyElfArchitecture(shell:Path) {
        val header=ByteArray(20)
        val count=Files.newInputStream(shell).use{it.read(header)}
        if(count<20||header[0]!=0x7f.toByte()||header[1]!=0x45.toByte()||header[2]!=0x4c.toByte()||header[3]!=0x46.toByte())return
        require(header[5]==1.toByte()){"Unsupported guest ELF byte order"}
        val machine=(header[18].toInt() and 255) or ((header[19].toInt() and 255) shl 8)
        val expected=when(abi()){"arm64-v8a"->183;"armeabi-v7a"->40;"x86_64"->62;"x86"->3;else->-1}
        require(machine==expected){"Rootfs architecture does not match ${abi()}. Select the matching rootfs."}
    }
    private fun safeParents(base:Path,p:Path) {
        var current=base
        for(part in base.relativize(p)) {
            current=current.resolve(part)
            if(!Files.exists(current,LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(current)
            require(Files.isDirectory(current,LinkOption.NOFOLLOW_LINKS)) { "Unsafe archive parent: $current" }
        }
    }
    private fun extract(archive:File,root:File,budget:Long,cancel:AtomicBoolean,progress:(String)->Unit) {
        val base=root.toPath().toAbsolutePath().normalize()
        val raw=archive.inputStream().buffered()
        raw.mark(8); val magic=ByteArray(6); val read=raw.read(magic); raw.reset()
        if(read>=4 && magic[0]==0x50.toByte() && magic[1]==0x4b.toByte()){raw.close();throw IOException("ZIP is not a supported Linux rootfs. Select tar, tar.gz or tar.xz.")}
        if(read>=4 && magic[0]==0x28.toByte() && magic[1]==0xb5.toByte()){raw.close();throw IOException("tar.zst is not yet supported. Select tar, tar.gz or tar.xz.")}
        val stream=when {
            read>=2 && (magic[0].toInt() and 255)==31 && (magic[1].toInt() and 255)==139 -> GZIPInputStream(raw)
            read>=6 && magic.contentEquals(byteArrayOf(0xfd.toByte(),0x37,0x7a,0x58,0x5a,0)) -> XZInputStream(raw,64*1024)
            else -> raw
        }
        var count=0; var bytes=0L
        val links=mutableListOf<Pair<Path,String>>()
        TarArchiveInputStream(stream).use { tar ->
            while(true) {
                if(cancel.get()) throw IOException("Installation cancelled")
                val entry=tar.nextTarEntry ?: break
                require(++count<=250000) { "Archive entry limit exceeded" }
                val path=safePath(base,entry.name)
                if(path==base) { require(entry.isDirectory); continue }
                safeParents(base,path.parent)
                when {
                    entry.isDirectory -> {
                        if(!Files.exists(path,LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(path)
                        require(Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS))
                    }
                    entry.isSymbolicLink -> {
                        require(!Files.exists(path,LinkOption.NOFOLLOW_LINKS))
                        // Preserve guest absolute targets without following them on the Android host.
                        Os.symlink(entry.linkName,path.toString())
                    }
                    entry.isLink -> links.add(path to entry.linkName)
                    entry.isFile -> {
                        require(!entry.isSparse) { "Sparse tar entries are not supported." }
                        require(entry.size>=0 && entry.size<=budget-bytes) { "Extraction exceeds storage budget. Increase it and retry." }
                        bytes+=entry.size
                        require(root.usableSpace>entry.size+16L*1024*1024) { "Device storage is full during extraction. Free space and retry." }
                        Files.newOutputStream(path,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE).use { out ->
                            val buffer=ByteArray(65536); var remaining=entry.size
                            while(remaining>0) {
                                if(cancel.get()) throw IOException("Installation cancelled")
                                val n=tar.read(buffer,0,minOf(buffer.size.toLong(),remaining).toInt())
                                if(n<0) throw EOFException("Truncated archive")
                                out.write(buffer,0,n); remaining-=n
                            }
                        }
                        // Never restore setuid/setgid bits or privileged device nodes.
                        Os.chmod(path.toString(), (entry.mode and 511) or 384)
                    }
                    else -> if(!entry.isCharacterDevice && !entry.isBlockDevice && !entry.isFIFO) error("Unsupported tar entry")
                }
                if(count%100==0) progress("Extracting $count entries · ${bytes/1048576} MiB")
            }
        }
        for((path,name) in links) {
            safeParents(base,path.parent)
            val target=safePath(base,name)
            // Do not create missing parents for link targets or follow symbolic links.
            var cur=base
            for(part in base.relativize(target.parent)) { cur=cur.resolve(part); require(Files.isDirectory(cur,LinkOption.NOFOLLOW_LINKS)) }
            require(Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS))
            Files.createLink(path,target)
        }
    }
}
