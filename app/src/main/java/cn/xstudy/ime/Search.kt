package cn.xstudy.ime

import java.io.InputStream
import java.text.Normalizer
import java.util.Locale


data class Card(
    val question:String, val answer:String, val options:String="", val explanation:String="",
    val subject:String="", val chapter:String="", val type:String="", val number:String="",
    val bank:String="", val id:Long=0
) {
    fun cells()=listOf(question,answer,options,explanation,subject,chapter,type,number,bank)
    fun title()=listOf(number,question).filter(String::isNotBlank).joinToString(". ")
    fun detail()=listOf(listOf(bank,subject,chapter,type).filter(String::isNotBlank).joinToString(" · "),
        title(),options,"答案  $answer",if(explanation.isBlank()) "" else "解析  $explanation")
        .filter(String::isNotBlank).joinToString("\n\n")
    fun valid()=question.isNotBlank() && answer.isNotBlank()
}

class Roman(input:InputStream) {
    private val map=arrayOfNulls<String>(65536)
    init {
        input.bufferedReader().useLines { it.forEach { line ->
            if(line.length>1) map[line[0].code]=line.substring(1).intern()
        } }
        // Common readings in the supplied engineering material
        for ((ch,v) in mapOf('传' to "chuan",'调' to "tiao",'差' to "cha",'率' to "lv",
            '应' to "ying",'长' to "chang",'重' to "zhong",'测' to "ce")) map[ch.code]=v
    }
    fun convert(raw:String):Pair<String,String> {
        val all=StringBuilder()
        val short=StringBuilder()
        for((i,c) in raw.withIndex()) {
            val v=when {
                c=='重' && raw.getOrNull(i+1)=='复' -> "chong"
                c=='率' && raw.getOrNull(i+1)=='领' -> "shuai"
                c=='行' && raw.getOrNull(i+1)=='业' -> "hang"
                c=='差' && raw.getOrNull(i+1)=='动' -> "cha"
                else -> map[c.code]
            }
            if(v==null){all.append(c);short.append(c)}
            else {all.append(v);short.append(v.first())}
        }
        return all.toString() to short.toString()
    }
}

class Lexicon(input:InputStream) {
    private val lines=input.bufferedReader().use { it.readLines() }
    fun get(key:String):List<String> {
        if(key.isEmpty()) return emptyList()
        val list=linkedSetOf<String>()
        // Binary search, including the longest convertible prefix of a sentence.
        for(n in minOf(32,key.length) downTo 1){
            val prefix=key.take(n)
            val i=lines.binarySearchBy(prefix) { it.substringBefore(' ') }
            if(i>=0) {
                val words=lines[i].substringAfter(' ').split(' ')
                if(n==key.length) list.addAll(words.take(90))
                else list.addAll(words.take(5))
            }
        }
        return list.toList()
    }
    fun consumed(key:String,word:String):Int {
        for(n in minOf(32,key.length) downTo 1) {
            val i=lines.binarySearchBy(key.take(n)) { it.substringBefore(' ') }
            if(i>=0 && word in lines[i].substringAfter(' ').split(' ')) return n
        }
        return key.length
    }
}

data class Indexed(val raw:String,val py:String,val abbr:String,val grams:String)
data class Hit(val card:Card,val score:Int,val approx:Boolean)
object Search {
    fun norm(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        .replace('ü','v').filter { it.isLetterOrDigit() }
    private fun width(c:Char)=if(c.code<128) 3 else 2
    fun index(c:Card,r:Roman):Indexed {
        val raw=listOf(c.question,c.answer,c.options,c.subject,c.chapter,c.number,c.type)
            .joinToString(" ") { norm(it) }
        val (py,abbr)=r.convert(raw)
        val tokens=HashSet<String>()
        for(s in arrayOf(raw,py,abbr)) for(i in s.indices) {
            if(s[i]==' ') continue
            for(n in 1..minOf(width(s[i]),s.length-i)){
                if(s[i+n-1]==' ') break
                tokens.add("g"+s.substring(i,i+n))
            }
        }
        return Indexed(raw,py,abbr,tokens.joinToString(" "))
    }
    private fun grams(s:String):List<String> {
        val out=linkedSetOf<String>()
        for(i in s.indices) {
            val end=minOf(s.length,i+width(s[i]))
            out.add("g"+s.substring(i,end))
            if(end==s.length) break
        }
        return out.toList()
    }
    private fun near(text:String,s:String):Boolean {
        if(s.length<3) return false
        for(i in 0..text.length-s.length+1) {
            var k=0
            while(k<s.length && i+k<text.length && text[i+k]==s[k]) k++
            if(k==s.length) return true
            if(text.regionMatches(i+k+1,s,k+1,s.length-k-1) ||
                text.regionMatches(i+k,s,k+1,s.length-k-1) ||
                text.regionMatches(i+k+1,s,k,s.length-k) ||
                (k+1<s.length && i+k+1<text.length && text[i+k]==s[k+1] &&
                 text[i+k+1]==s[k] && text.regionMatches(i+k+2,s,k+2,s.length-k-2))) return true
        }
        return false
    }
    fun run(q:String,r:Roman,load:(String,Int,(Card,Indexed)->Unit)->Unit):List<Hit> {
        val words=q.trim().split(Regex("\\s+")).map(::norm).filter(String::isNotBlank).distinct()
        if(words.isEmpty()) return emptyList()
        val found=linkedMapOf<Long,Hit>()
        fun pass(keys:List<String>,fuzzy:Boolean,penalty:Int) {
            val tokens=keys.flatMap(::grams).distinct()
            val decimated=if(tokens.size<=16) tokens else (0..15).map{tokens[it*tokens.lastIndex/15]}
            val expr=if(fuzzy) {
                val word=keys.maxBy { it.length }
                if(word.length<3) return
                val parts=if(word.length<6) word.map { "g$it" } else
                    listOf(word.take(2),word.takeLast(2),word.substring(word.length/2-1,word.length/2+1)).flatMap(::grams)
                parts.distinct().take(8).joinToString(" OR ")
            } else decimated.joinToString(" ")
            load(expr,if(fuzzy) 650 else 260) { card,x ->
                if(card.id !in found) {
                    var score=0
                    var edits=0
                    for(k in keys) {
                        val a=x.raw.indexOf(k)
                        val b=x.py.indexOf(k)
                        val d=x.abbr.indexOf(k)
                        val v=when {
                            k==x.raw.substringBefore(' ') -> 1400
                            k==x.raw.substringAfter(' ').substringBefore(' ') -> 900
                            a>=0 -> if(a<x.raw.indexOf(' ')) 780-minOf(a,135) else 490
                            b>=0 -> if(b<x.py.indexOf(' ')) 610-minOf(b,135) else 350
                            d>=0 -> if(d<x.abbr.indexOf(' ')) 550-minOf(d,135) else 300
                            fuzzy && edits==0 && (near(x.raw,k) || near(x.py,k) || near(x.abbr,k)) -> {edits++;100}
                            else -> -1000000
                        }
                        score+=v
                    }
                    if(score>0 && keys.size==1 && card.answer.length>3) {
                        // Prefer explanations of the searched concept to short true/false responses.
                        val definition=card.question.contains("物理意义") || card.question.contains("的定义是") ||
                            card.question.contains("什么是") || card.question.contains("是指")
                        if(definition && score>=400) score+=145
                    }
                    if(score>0) found[card.id]=Hit(card,score-penalty-minOf(card.question.length,100),penalty>0||edits!=0)
                }
            }
        }
        pass(words,false,0)
        if(found.isEmpty()) {
            val phonetic=words.map { r.convert(it).first }
            if(phonetic!=words) pass(phonetic,false,120)
            if(found.isEmpty()) pass(words,true,200)
        }
        return found.values.sortedByDescending { it.score }.take(80)
    }
}