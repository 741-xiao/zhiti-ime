package cn.xstudy.ime

import android.app.Application
import android.content.*
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Looper
import android.view.*
import android.view.inputmethod.*
import android.widget.*
import android.text.InputType
import java.io.StringWriter
import java.io.File
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class DeviceTest {
    val app:Application get()=RuntimeEnvironment.getApplication()
    @Test fun catalog(){
        val db=Store.of(app)
        assertEquals(616,db.banks().first().count)
        val top=db.search("lmd").first().card
        println(top.detail())
        assertTrue("输出变化量" in top.answer)
        assertTrue(db.search("传感器 迟滞").isNotEmpty())
        assertTrue(db.search("lingmindu").isNotEmpty())
        assertTrue(db.search("零敏度").first().approx)
        db.create("实验")
        val c=Card("SQL delete","删除指定记录",subject="数据库")
        assertEquals(1,db.save(listOf(c),"实验").added)
        assertEquals(1,db.save(listOf(c),"实验").unchanged)
        assertEquals(1,db.save(listOf(c.copy(answer="删除记录")),"实验").updated)
        val result=db.search("sql delete").first().card
        assertEquals("删除记录",result.answer)
        db.enable("实验",false)
        assertTrue(db.search("sql delete").isEmpty())
        val backup=StringWriter()
        db.export(backup,null)
        db.remove("实验")
        val draft=Formats.json(backup.toString())
        assertEquals(1,db.save(draft.cards(),null,true,draft.flags).added)
        assertEquals(false,db.banks().last().enabled)
        db.delete(result.id)
        db.remove("实验")
        assertEquals(616,db.banks().first().count)
    }
    @Test fun registered(){
        val info=app.packageManager.getServiceInfo(ComponentName(app,Keyboard::class.java),PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_INPUT_METHOD",info.permission)
        assertTrue(info.exported)
        assertTrue(info.metaData.containsKey("android.view.im"))
        // Robolectric does not grant normal permissions to the test Application. The
        // signed archive is checked separately by ArchiveTest.
        assertEquals(PackageManager.PERMISSION_DENIED,app.checkSelfPermission("android.permission.INTERNET"))
        val ctrl=Robolectric.buildActivity(MainActivity::class.java).setup()
        assertNotNull(ctrl.get().window.decorView)
        ctrl.pause().stop().destroy()
    }

    class Probe:Keyboard(){
        val received=StringBuilder()
        private val connection by lazy {object:BaseInputConnection(View(this),true){
            override fun commitText(text:CharSequence?,newCursorPosition:Int):Boolean {received.append(text);return true}
        }}
        override fun getCurrentInputConnection():InputConnection=connection
    }
    @Test fun formats(){
        for(f in File("../examples").listFiles()!!.sortedBy{it.name}){
            val d=Document.parse(app,f.name,f.readBytes())
            println(f.name+" "+d.size+" "+d.get(0))
            assertTrue(f.name,d.get(0).valid())
            assertEquals(f.name,"非电量；电量",d.get(0).answer.replace(" ",""))
        }
    }
    @Test fun typing(){
        val svc=Robolectric.buildService(Probe::class.java).create()
        val ime=svc.get()
        ime.onStartInput(EditorInfo().apply{inputType=1},false)
        val root=ime.onCreateInputView()
        fun find(v:View,s:String):TextView? {
            if(v is TextView && v.text.toString()==s)return v
            if(v is ViewGroup)for(i in 0 until v.childCount)find(v.getChildAt(i),s)?.let{return it}
            return null
        }
        fun waitKey(s:String):TextView{
            repeat(400) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(30))
                find(root,s)?.let{return it}
                Thread.sleep(12)
            }
            error("未出现按键 $s")
        }
        fun click(s:String){assertTrue(waitKey(s).performClick())}
        fun type(s:String){s.forEach{click(it.toString())}}
        type("nihao");click("你好");click("中");type("hello")
        assertEquals("你好hello",ime.received.toString())
        val db=Store.of(app)
        val longAnswer="完整答案".repeat(1000)
        db.save(listOf(Card("uniquelong",longAnswer)),"键盘验证")
        click("查题库");type("uniquelong")
        click("展开")
        assertEquals("你好hello",ime.received.toString())
        click("输入完整答案")
        assertEquals("你好hello"+longAnswer,ime.received.toString())
        click("查题库");type("lmd");waitKey("展开")
        ime.onStartInput(EditorInfo().apply{inputType=0x81},false)
        assertNull(find(root,"展开"));assertNull(find(root,"查题库"))
        type("ab")
        assertTrue(ime.received.endsWith("ab"))
        db.remove("键盘验证")
        svc.destroy()
    }
    @Test fun passwords(){
        for(t in listOf(0x81,0x91,0xe1,0x12,0)) assertTrue(Policy.privateField(t,0))
        assertTrue(Policy.privateField(1,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
        assertFalse(Policy.privateField(1,0))
    }
}
