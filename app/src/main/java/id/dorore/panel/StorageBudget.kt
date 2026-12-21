package id.dorore.panel
import java.math.BigDecimal
import java.math.RoundingMode
object StorageBudget {
    private const val MIN=64
    private const val MAX=256*1024
    fun parse(input:String):Int? {
        val match=Regex("""^([0-9]+(?:[.,][0-9]+)?)\s*(MB|MIB|GB|GIB)?$""",RegexOption.IGNORE_CASE).matchEntire(input.trim())?:return null
        return runCatching{
            val value=BigDecimal(match.groupValues[1].replace(',','.'))
            val factor=if(match.groupValues[2].uppercase().startsWith("G"))1024 else 1
            val mib=value.multiply(BigDecimal(factor)).setScale(0,RoundingMode.CEILING).intValueExact()
            mib.takeIf{it in MIN..MAX}
        }.getOrNull()
    }
    fun suggest(availableMiB:Long):Int=(availableMiB-32).coerceIn(MIN.toLong(),512L).toInt()
    fun label(mib:Int):String=if(mib>=1024 && mib%1024==0) "${mib/1024} GiB" else "$mib MiB"
}
