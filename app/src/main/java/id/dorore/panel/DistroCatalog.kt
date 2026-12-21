package id.dorore.panel

data class DistroImage(val name:String,val url:String,val sha256:String?,val suggestedMiB:Int)
object DistroCatalog {
    private fun pd(name:String,version:String,stem:String,arch:String,sha:String,miB:Int)=DistroImage(name,"https://github.com/termux/proot-distro/releases/download/v$version/$stem-$arch-pd-v$version.tar.xz",sha,miB)
    // Checksums from Termux proot-distro v4.24.0 distribution plug-ins.
    fun images(abi:String):List<DistroImage> {
        val arch=when(abi){"arm64-v8a"->"aarch64";"armeabi-v7a"->"arm";"x86"->"i686";"x86_64"->"x86_64";else->return emptyList()}
        val alpine=when(arch){"arm"->"armv7";"i686"->"x86";else->arch}
        val result=mutableListOf(DistroImage("Alpine 3.22.0","https://dl-cdn.alpinelinux.org/alpine/v3.22/releases/$alpine/alpine-minirootfs-3.22.0-$alpine.tar.gz",null,256))
        val debian=mapOf("aarch64" to "3a841a794ae5999b33e33b329582ed0379d4f54ca62c6ce5a8eb9cff5ef8900b","arm" to "85861ab139d4042302796cf46a93a9efbcb4808c06f7a1ae5fb71812f4564424","i686" to "1fb3a6b0ea679e3797b35984049abf22bfe3b6ab79e9bb98cdfc54994712e1e4","x86_64" to "675e534333adcbf369e97abda3088927651e5d91612ae5727c52ff2284f4b8c8")
        val ubuntu=mapOf("aarch64" to "91acaa786b8e2fbba56a9fd0f8a1188cee482b5c7baeed707b29ddaa9a294daa","arm" to "2afb7e1ff17983fa2cf4c57edeea6be427ffb0359d8628b24a147b4c8aa276d5","x86_64" to "3a769bce23985effb504140d43b6ddd73dac9e261d1932894afa31de81e45414")
        val fedora=mapOf("aarch64" to "837ccdbd862c96bf7140c0c21f32f2b89b7c910cb5760e6d5946c425c640524c","x86_64" to "db2fd4267fa38b1dc10178b8e9e8e0f6d5a100360b8e2ba2d7fd4916225619fd")
        val void=mapOf("aarch64" to "4430ed51e4c68252ee968c6ea19b1e00333ee9e77f1bda690901632b76322139","arm" to "03c3b23d44c5c1f913c00e28204c4566a83dbf451db4d91cfb14f366950f99c8","i686" to "69903dd6ea907a17a3be43ef8163d8146227c557919058b9b014102a857f8dfa","x86_64" to "c84e1927c584c7fa1f12662e572f6d1e2c653a4cb712faa1aaddc8e37ed46708")
        val archlinux=mapOf("aarch64" to "b7e4cfb1414a281f90bfd39a503f72f38e03c31b356927972f797988fb48b5b1","arm" to "25ccafc3234bc9e0cd37ea240a4b6ec349464e88cf22e9db0d11a9f1a927d336","i686" to "eb9221cfb51b1f39da958b7a7ea6ea7ddfa66297d0cded18bb14591502a9d151","x86_64" to "a0cf76c31c79e260766dee80657bd7683fa30dafe900952018264462c1728e17")
        debian[arch]?.let{result.add(pd("Debian 12","4.17.3","debian-bookworm",arch,it,2048))}
        ubuntu[arch]?.let{result.add(pd("Ubuntu 24.04","4.18.0","ubuntu-noble",arch,it,4096))}
        fedora[arch]?.let{result.add(pd("Fedora","4.23.0","fedora",arch,it,4096))}
        void[arch]?.let{result.add(pd("Void Linux","4.22.1","void",arch,it,2048))}
        archlinux[arch]?.let{result.add(pd("Arch Linux","4.22.1","archlinux",arch,it,4096))}
        return result
    }
}
