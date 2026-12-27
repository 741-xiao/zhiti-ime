package cn.xstudy.ime

import java.io.File
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** Host benchmark using the app's actual SQLiteOpenHelper and Robolectric native SQLite. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class StoreBenchmark{
    @Test fun scale(){
        val app=RuntimeEnvironment.getApplication()
        val db=Store.of(app)
        val source=Formats.json(app.assets.open("bank.json").bufferedReader().use{it.readText()}).cards()
        val t=System.nanoTime()
        var high=0L
        val rt=Runtime.getRuntime()
        var inserted=0
        while(inserted<100000){
            val list=List(1000){k->
                val i=k+inserted
                val c=source[i%source.size]
                c.copy(question=c.question+" 批次"+(i/source.size),number=(i+1).toString())
            }
            assertEquals(1000,db.save(list,"基准").added)
            inserted+=list.size
            high=maxOf(high,rt.totalMemory()-rt.freeMemory())
            if(inserted%20000==0)println("inserted=$inserted")
        }
        val sec=(System.nanoTime()-t)/1e9
        assertEquals(100000,db.banks().first{it.name=="基准"}.count)
        db.enable(Store.SEED,false)
        val size=app.getDatabasePath("zhiti.db").parentFile!!.listFiles()!!.sumOf{it.length()}
        check(size>0L) { "Database file missing from test sandbox" }
        println("Store rows=$inserted insertSec=$sec dbMiB="+size/1048576+" JVMHeapSampleMiB="+high/1048576)
        val terms=listOf("灵敏度","lmd","lingmindu","传感器 迟滞","电涡流","热电偶","电阻应变片","霍尔电压","差动变压器","光电效应")
        // Distinct trailing spaces bypass the application's raw query result cache.
        val times=List(200){i->
            val term=terms[i%terms.size]+" ".repeat(i/terms.size)
            val start=System.nanoTime()
            val result=db.search(term)
            val ms=(System.nanoTime()-start)/1e6
            assertTrue(term,result.isNotEmpty())
            if(i%terms.size==1)assertTrue(result.first().card.answer.contains("输出变化量"))
            ms
        }.sorted()
        println("Store 200 queries no result cache ms median="+times[99]+" p95="+times[189]+" max="+times.last()+" below50="+times.count{it<50})
        assertTrue(db.search("零敏度").first().approx)
        db.close()
    }
}