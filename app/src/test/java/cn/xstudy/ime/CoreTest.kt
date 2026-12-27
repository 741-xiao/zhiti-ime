package cn.xstudy.ime

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.sql.DriverManager
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.ByteArrayOutputStream

class CoreTest {
    private val assets=File("src/main/assets")
    private val roman=Roman(File(assets,"han.txt").inputStream())
    private val seed=Formats.json(File(assets,"bank.json").readText()).cards()
    @Test fun bank(){
        assertEquals(616,seed.size)
        assertEquals((1..616).toList(),seed.map{it.number.toInt()});assertTrue(seed.all(Card::valid))
        assertTrue(seed[309].answer.contains("电磁感应原理"))
        assertTrue(seed[608].explanation.contains("计算电桥输出"))
        assertTrue(seed.filter{it.type=="判断题"}.all{it.answer in listOf("正确","错误")})
        val csv=Formats.csv(Formats.decode(File("../examples/传感器616题.csv").readBytes())).cards()
        assertEquals(seed,csv)
    }
    @Test fun pinyin() {
        val lex=Lexicon(File(assets,"words.txt").inputStream())
        assertEquals("你好",lex.get("nihao").first())
        assertEquals("灵敏度",lex.get("lmd").first())
        assertEquals(5,lex.consumed("nihaoma","你好"))
        assertEquals("lingmindu" to "lmd",roman.convert("灵敏度"))
    }
    @Test fun imports(){
        val rows=Formats.text("科目：物理\n1. 测量？\nA. 甲 B. 乙\n答案：B\n解析：理由\n2. 说法【错误】\n3. 不完整").cards()
        assertEquals(3,rows.size);assertEquals("物理",rows[0].subject)
        assertEquals("B",rows[0].answer);assertEquals("错误",rows[1].answer)
        assertFalse(rows[2].valid())
        assertEquals("甲,乙\n丙",Formats.csv("题目,答案\r\n题,\"甲,乙\n丙\"").get(0).answer)
        fun office(name:String,xml:String):ByteArray {
            val stream=ByteArrayOutputStream()
            ZipOutputStream(stream).use { it.putNextEntry(ZipEntry(name));it.write(xml.toByteArray()) }
            return stream.toByteArray()
        }
        assertEquals("乙",Formats.office(office("word/document.xml","<d><p><t>题目：甲</t></p><p><t>答案：乙</t></p></d>"),true).get(0).answer)
        assertEquals("乙",Formats.office(office("xl/worksheets/sheet1.xml","<sheet><row><c r='A1'><v>甲</v></c><c r='B1'><v>乙</v></c></row></sheet>"),false).get(0).answer)
    }
    @Test fun pressure() {
        val file=File.createTempFile("zhiti",".db",File("build"))
        try {
            Class.forName("org.sqlite.JDBC")
            DriverManager.getConnection("jdbc:sqlite:"+file.absolutePath).use { db ->
                val n=100000
                val start=System.nanoTime()
                val runtime=Runtime.getRuntime()
                var heap=0L
                db.createStatement().use {
                    it.execute("CREATE VIRTUAL TABLE terms USING fts4(grams, tokenize=simple)")
                    it.execute("CREATE TABLE cards(id INTEGER PRIMARY KEY, q,a,o,e,s,ch,t,num,b,raw,py,abbr)")
                }
                db.autoCommit=false
                db.prepareStatement("INSERT INTO terms(docid,grams) VALUES(?,?)").use { f->
                    db.prepareStatement("INSERT INTO cards VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)").use {p->
                        repeat(n){i->
                            val base=seed[i%616]
                            val c=base.copy(question=base.question+" 批次"+(i/616),number=(i+1).toString())
                            val x=Search.index(c,roman)
                            p.setInt(1,i+1)
                            (c.cells()+listOf(x.raw,x.py,x.abbr)).forEachIndexed{j,s->p.setString(j+2,s)}
                            p.executeUpdate()
                            f.setInt(1,i+1);f.setString(2,x.grams);f.executeUpdate()
                            if(i%250==0)heap=maxOf(heap,runtime.totalMemory()-runtime.freeMemory())
                        }
                    }
                }
                db.commit()
                println("rows=$n indexSec="+(System.nanoTime()-start)/1e9+" dbMiB="+file.length()/1048576+" heapSampleMaxMiB="+heap/1048576)
                fun lookup(q:String)=Search.run(q,roman){expr,limit,receive->
                    db.prepareStatement("SELECT cards.* FROM terms CROSS JOIN cards ON cards.id=terms.docid WHERE terms MATCH ? LIMIT $limit").use {p->
                        p.setString(1,expr)
                        p.executeQuery().use {res->
                            while(res.next())receive(Card(res.getString(2),res.getString(3),res.getString(4),res.getString(5),res.getString(6),res.getString(7),res.getString(8),res.getString(9),res.getString(10),res.getLong(1)),
                                Indexed(res.getString(11),res.getString(12),res.getString(13),""))
                        }
                    }
                }
                val cases=listOf("灵敏度","lmd","lingmindu","传感器 迟滞","电涡流","热电偶","电阻应变片","霍尔电压","差动变压器","光电效应")
                for(q in cases+listOf("零敏度","灵敏渡","灵悯度","lingmimdu",seed[5].question,"100000")){
                    val hits=lookup(q)
                    println(q+" => "+hits.firstOrNull()?.card?.question?.take(34))
                    assertTrue(q,hits.isNotEmpty())
                    if(q=="lmd" || q=="零敏度" || q=="lingmimdu") assertTrue(hits.any{"灵敏度" in it.card.question+it.card.answer})
                }
                val ms=List(200){i->
                    val before=System.nanoTime()
                    lookup(cases[i%cases.size])
                    (System.nanoTime()-before)/1e6
                }.sorted()
                println("warm 200 no result cache (ms) median="+ms[99]+" p95="+ms[189]+" max="+ms.last())
            }
        }finally{file.delete()}
    }
}