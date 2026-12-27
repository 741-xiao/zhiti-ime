package cn.xstudy.ime

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

class Draft(val columns:List<String>,val rows:List<List<String>>,val flags:Map<String,Boolean> = emptyMap(),val notice:String="",val header:List<String>?=null) {
    val mapping=IntArray(Formats.names.size){i->columns.indexOfFirst{it.trim().lowercase() in Formats.aliases[i]}}
    var includeHeader=false
    val changes=mutableMapOf<Int,Card>()
    val excluded=mutableSetOf<Int>()
    val size get()=rows.size+if(includeHeader)1 else 0
    fun get(i:Int):Card {
        changes[i]?.let{return it}
        val row=if(includeHeader && i==0) header!! else rows[if(includeHeader)i-1 else i]
        fun v(j:Int)=row.getOrNull(mapping[j])?.trim().orEmpty()
        val opts=columns.indices.filter{ columns[it].matches(Regex("(?i)(选项)?[A-H]")) }
            .mapNotNull { n->row.getOrNull(n)?.takeIf(String::isNotBlank)?.let{columns[n]+". "+it} }
        return Card(v(0),v(1),v(2).ifEmpty{opts.joinToString("\n")},v(3),v(4),v(5),v(6),v(7),v(8))
    }
    fun cards()=(0 until size).filter { it !in excluded }.map{get(it)}
}
object Formats {
    val names="question answer options explanation subject chapter type number bank".split(' ')
    val labels="题目 答案 选项 解析 科目 章节 题型 题号 题库".split(' ')
    val aliases=listOf("question 题目 题干 问题 标题 题 问 q","answer 答案 正确答案 参考答案 答 解答",
        "options 选项 choices","explanation 解析 说明 分析 analysis 答案解析","subject 科目 学科 课程","chapter 章节 章 分类",
        "type 题型 类型","number 题号 序号 编号","bank 题库 题库名").map{it.split(' ')}
    fun json(input:String):Draft {
        val root=if(input.trimStart().startsWith("{"))JSONObject(input) else null
        val arr=if(root==null) JSONArray(input) else root.optJSONArray("questions") ?: JSONArray().put(root)
        val states=mutableMapOf<String,Boolean>()
        root?.optJSONObject("banks")?.let{ b->b.keys().forEach{states[it]=b.getBoolean(it)} }
        val fields=linkedSetOf<String>()
        for(i in 0 until arr.length())fields.addAll(arr.getJSONObject(i).keys().asSequence())
        val cols=fields.toList()
        val rows=List(arr.length()){i->
            val obj=arr.getJSONObject(i)
            cols.map { k->when(val v=obj.opt(k)){
                null,JSONObject.NULL -> ""
                is JSONArray -> List(v.length()){v.getString(it)}.joinToString("\n")
                else -> v.toString()
            }}
        }
        return Draft(cols,rows,states)
    }
    fun table(rows:List<List<String>>):Draft {
        require(rows.isNotEmpty()){"未找到非空行"}
        val first=rows.first()
        val header=first.count{ f->aliases.any{f.trim().lowercase() in it} }>=2
        val cols=List(rows.maxOf{it.size}){i->if(header)first.getOrNull(i)?:"列"+(i+1) else "列"+(i+1)}
        return if(header)Draft(cols,rows.drop(1),notice="首行识别为表头，请检查列对应关系。",header=first)
        else Draft(cols,rows,notice="无标准表头，暂按前两列作为题目与答案，请检查映射。").apply {mapping[0]=0;if(cols.size>1)mapping[1]=1}
    }
    fun csv(s:String,sep:Char=','):Draft {
        val rows=mutableListOf<List<String>>()
        val row=mutableListOf<String>()
        val field=StringBuilder()
        var quote=false;var i=0
        while(i<=s.length){
            val c=s.getOrNull(i++)?:'\n'
            when {
                c=='"' && quote && s.getOrNull(i)=='"'->{field.append('"');i++}
                c=='"' && (quote || field.isEmpty())->quote=!quote
                !quote && (c==sep || c=='\r' || c=='\n')->{
                    row.add(field.toString());field.clear()
                    if(c!=sep){
                        if(row.any(String::isNotBlank))rows.add(row.toList())
                        row.clear()
                    }
                }
                else->field.append(c)
            }
        }
        require(!quote){"CSV 引号未闭合"}
        return table(rows)
    }
    fun text(input:String):Draft {
        val s=input.replace("\r","").trim()
        if(s.lineSequence().first().contains('\t'))return csv(s,'\t')
        val start=Regex("(?m)^(?=(?:\\d+[.、．]\\s*(?!\\d)|(?:问题|题目|题干|问|Q)\\s*[：:]))")
        val parts=if(start.containsMatchIn(s))s.split(start) else s.split(Regex("\n\\s*\n"))
        var subject="";var chapter="";var type=""
        val result=mutableListOf<List<String>>()
        for(part in parts) {
            val lines=part.trim().lines().toMutableList()
            val meta=mutableMapOf<String,String>()
            lines.removeAll {line->
                val m=Regex("^(科目|章节|题型|题库)[：:]\\s*(.+)").matchEntire(line.trim())
                if(m!=null)meta[m.groupValues[1]]=m.groupValues[2]
                m!=null
            }
            if(lines.all(String::isBlank)){
                subject=meta["科目"]?:subject;chapter=meta["章节"]?:chapter;type=meta["题型"]?:type
                continue
            }
            val body=lines.joinToString("\n").trim()
            val no=Regex("^([0-9]+)[.、．]\\s*").find(body)?.groupValues?.get(1).orEmpty()
            val clean=body.replaceFirst(Regex("^(?:[0-9]+[.、．]|(?:题目|题干|问题|问|Q)[：:])\\s*"),"")
                .replace(Regex("【(正确|错误|对|错)】"),"答案：$1")
            val xp=clean.split(Regex("(?:答案解析|解析|分析)[：:]"),limit=2)
            val qa=xp[0].split(Regex("(?:参考答案|正确答案|答案|答|(?m:^A))[：:]"),limit=2)
            val qo=qa[0].split(Regex("(?:选项[：:]|(?=\\bA[.．、]))"),limit=2)
            val opt=qo.getOrNull(1).orEmpty()
            val ans=qa.getOrNull(1)?.trim().orEmpty()
            val inferred=when {
                opt.isNotBlank()->"选择题"
                ans in setOf("正确","错误","对","错")->"判断题"
                "__" in qo[0]->"填空题"
                else->""
            }
            result.add(Card(qo[0],ans,opt,xp.getOrNull(1).orEmpty(),meta["科目"]?:subject,meta["章节"]?:chapter,
                meta["题型"]?:type.ifEmpty{inferred},no,meta["题库"].orEmpty()).cells())
        }
        return Draft(names,result,notice="文本分段可能包含页眉、换行与子题，请逐条核对。缺答案的行须修正或明确排除。")
    }
    fun decode(bytes:ByteArray):String {
        val b=ByteBuffer.wrap(bytes)
        val enc=if(bytes.size>=2 && b.getShort(0).toInt() in listOf(-2,-257)) Charsets.UTF_16 else Charsets.UTF_8
        return runCatching{enc.newDecoder().decode(b).toString()}.getOrElse{
            Charset.forName("GB18030").newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        }.removePrefix("\uFEFF")
    }
    private fun scan(data:ByteArray,event:(String,Attributes?,String?)->Unit) {
        val factory=SAXParserFactory.newInstance().apply {isNamespaceAware=true}
        require(!String(data,Charsets.ISO_8859_1).contains("<!DOCTYPE")){"文档包含不支持的 DTD"}
        factory.newSAXParser().parse(ByteArrayInputStream(data),object:DefaultHandler(){
            val buf=StringBuilder()
            override fun resolveEntity(publicId:String?,systemId:String?):org.xml.sax.InputSource=error("禁止外部引用")
            override fun startElement(uri:String,localName:String,qName:String,a:Attributes){
                buf.clear();event(localName,a,null)
            }
            override fun characters(ch:CharArray,start:Int,length:Int){buf.append(ch,start,length)}
            override fun endElement(uri:String,localName:String,qName:String){event(localName,null,buf.toString());buf.clear()}
        })
    }
    fun office(data:ByteArray,word:Boolean):Draft {
        val files=sortedMapOf<String,ByteArray>()
        var remaining=48*1024*1024
        ZipInputStream(ByteArrayInputStream(data)).use { z->
            while(true) {
                val name=z.nextEntry?.name?:break
                val wanted=name=="word/document.xml" || name=="xl/sharedStrings.xml" || name.matches(Regex("xl/worksheets/sheet\\d+.xml"))
                val out=java.io.ByteArrayOutputStream()
                val buf=ByteArray(8192)
                while(true){
                    val n=z.read(buf);if(n<0)break
                    remaining-=n;require(remaining>=0){"文档解压后超过 48 MiB，请拆分"}
                    if(wanted)out.write(buf,0,n)
                }
                if(wanted)files[name]=out.toByteArray()
            }
        }
        if(word){
            val b=StringBuilder()
            scan(files["word/document.xml"]?:error("缺少 Word 正文")) {tag,_,v->
                if(v!=null) when(tag){
                    "t"->b.append(v)
                    "p","br","tr"->b.append('\n')
                    "tab"->b.append('\t')
                    "tc"->{if(b.endsWith("\n"))b.setLength(b.length-1);b.append('\t')}
                }
            }
            return text(b.toString())
        }
        val strings=mutableListOf<String>()
        val b=StringBuilder()
        files["xl/sharedStrings.xml"]?.let{xml->scan(xml){tag,_,v->
            if(tag=="si" && v==null)b.clear()
            if(tag=="t" && v!=null)b.append(v)
            if(tag=="si" && v!=null)strings.add(b.toString())
        }}
        val rows=mutableListOf<List<String>>()
        for((name,xml) in files) if(name.startsWith("xl/worksheets/")){
            var row=mutableListOf<String>();var shared=false;var col=0;var formula=false
            scan(xml){tag,a,v->
                when{
                    tag=="row" && a!=null->row=mutableListOf()
                    tag=="c" && a!=null->{
                        b.clear();formula=false;shared=a.getValue("t")=="s"
                        col=a.getValue("r")?.takeWhile{it in 'A'..'Z'}?.fold(0){n,c->n*26+(c-'A'+1)}?.minus(1)?:row.size
                        require(col in 0..511){"表格列数超过 512"}
                    }
                    tag=="f"->formula=true
                    (tag=="t"||tag=="v") && v!=null->b.append(v)
                    tag=="c" && v!=null->{
                        require(!formula||b.isNotBlank()){"公式无缓存值，请将公式转为值后导入"}
                        while(row.size<=col)row.add("")
                        row[col]=if(shared)strings[b.toString().toInt()] else b.toString()
                    }
                    tag=="row" && v!=null && row.any(String::isNotBlank)->rows.add(row)
                }
            }
        }
        return table(rows)
    }
}