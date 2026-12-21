package id.dorore.panel
object ServerPolicy {
    fun validPort(p:Int)=p in 1024..65535
    fun quote(s:String):String="'"+s.replace("'","'\\''")+"'"
    fun publicKey(input:String):String? {
        val fields=input.trim().split(Regex("\\s+"),limit=3)
        if(fields.size<2||fields[0] !in setOf("ssh-ed25519","ssh-rsa","ecdsa-sha2-nistp256","ecdsa-sha2-nistp384","ecdsa-sha2-nistp521")||fields[1].length>16000)return null
        return runCatching{
            val bytes=java.util.Base64.getDecoder().decode(fields[1]);require(bytes.size in 16..12000)
            val n=java.nio.ByteBuffer.wrap(bytes).int;require(n in 1..100&&n+4<=bytes.size)
            require(String(bytes,4,n,Charsets.US_ASCII)==fields[0])
            "${fields[0]} ${fields[1]}"
        }.getOrNull()
    }
    fun sshCommand(key:String,port:Int,lan:Boolean):String {
        val safeKey=publicKey(key)?:error("Invalid OpenSSH public key")
        require(validPort(port))
        val host=if(lan)"0.0.0.0" else "127.0.0.1"
        // No password authentication, no default password, no automatic external tunnels.
        return """
set -eu
if ! command -v dropbear >/dev/null 2>&1; then
  if command -v apk >/dev/null 2>&1; then apk add --no-cache dropbear
  elif command -v apt-get >/dev/null 2>&1; then apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends dropbear-bin
  elif command -v dnf >/dev/null 2>&1; then dnf install -y dropbear
  elif command -v pacman >/dev/null 2>&1; then pacman -S --needed --noconfirm dropbear
  elif command -v xbps-install >/dev/null 2>&1; then xbps-install -Sy dropbear
  else echo 'Install dropbear with your guest package manager first.'; exit 1; fi
fi
umask 077
mkdir -p /root/.ssh /root/.dorore-ssh
chmod 700 /root/.ssh /root/.dorore-ssh
touch /root/.ssh/authorized_keys
chmod 600 /root/.ssh/authorized_keys
grep -Fqx -- ${quote(safeKey)} /root/.ssh/authorized_keys || printf '%s\n' ${quote(safeKey)} >> /root/.ssh/authorized_keys
if [ ! -s /root/.dorore-ssh/hostkey ]; then dropbearkey -t ed25519 -f /root/.dorore-ssh/hostkey; fi
dropbearkey -y -f /root/.dorore-ssh/hostkey
exec dropbear -F -E -s -g -j -k -p $host:$port -P /root/.dorore-ssh/dropbear.pid -r /root/.dorore-ssh/hostkey
""".trimIndent()
    }
}
