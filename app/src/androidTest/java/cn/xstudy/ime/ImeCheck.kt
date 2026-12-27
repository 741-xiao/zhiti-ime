package cn.xstudy.ime

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.TextView

/** Run on an isolated emulator, Android 10+, after enabling and choosing this IME. */
class ImeCheck:Instrumentation(){
    override fun onCreate(arguments:Bundle?){super.onCreate(arguments);start()}
    private fun status(s:String)=sendStatus(0,Bundle().apply{putString("stream","\n$s")})
    private fun find(v:View,s:String):TextView? {
        if(v.visibility!=View.VISIBLE)return null
        if(v is TextView && (v.text.toString()==s||v.hint?.toString()==s))return v
        if(v is ViewGroup)for(i in 0 until v.childCount)find(v.getChildAt(i),s)?.let{return it}
        return null
    }
    private fun get(s:String):TextView?=WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull{find(it,s)}
    private fun waitUntil(label:String,ok:()->Boolean){
        val end=SystemClock.uptimeMillis()+90000
        while(SystemClock.uptimeMillis()<end){
            var success=false
            runOnMainSync{success=ok()}
            if(success)return
            SystemClock.sleep(250)
        }
        error("超时 $label")
    }
    private fun click(s:String){waitUntil(s){get(s)?.performClick()==true}}
    private fun type(s:String){s.forEach{click(it.toString())}}
    private fun focus(field:EditText){
        runOnMainSync{
            field.requestFocus()
            field.context.getSystemService(InputMethodManager::class.java).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT)
        }
    }
    override fun onStart(){
        val result=Bundle()
        try{
            require(android.os.Build.VERSION.SDK_INT>=29)
            val db=Store.of(targetContext)
            require(db.banks().any{it.name==Store.SEED && it.count==616})
            status("616 seed OK")
            val a=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            click("键盘试用与隐私检查")
            lateinit var editor:EditText
            lateinit var password:EditText
            runOnMainSync{
                editor=get("试试 nihao，或查题库输入 lmd") as EditText
                password=get("请勿输入真实密码") as EditText
            }
            focus(editor)
            waitUntil("启用输入法"){get("查题库")!=null}
            status("IME bound OK")
            type("nihao");click("你好")
            waitUntil("中文"){editor.text.toString()=="你好"}
            click("中");type("abc")
            waitUntil("English"){editor.text.toString()=="你好abc"}
            status("Chinese English OK")
            click("查题库");type("lmd")
            click("展开")
            waitUntil("查询隔离"){editor.text.toString()=="你好abc"}
            click("输入完整答案")
            waitUntil("answer"){editor.text.toString().contains("输出变化量")}
            status("search and commit OK")
            val c=db.search("金属探测器工作原理").first().card
            check(c.answer.length>200)
            runOnMainSync{editor.setText("")}
            click("查题库");type("jinshutanceqigongzuoyuanli")
            click("展开");click("输入完整答案")
            waitUntil("long answer"){editor.text.toString()==c.answer}
            status("long answer OK "+c.answer.length)
            click("查题库");type("lmd")
            focus(password)
            waitUntil("password"){get("隐私输入 · 联想已关闭")!=null && get("查题库")==null && get("展开")==null}
            type("xyz")
            waitUntil("password text"){password.text.toString()=="xyz"}
            status("password OK")
            runOnMainSync{a.finish()}
            result.putString("stream","\nPASS")
            finish(Activity.RESULT_OK,result)
        }catch(t:Throwable){
            result.putString("stream","\nFAIL "+t.stackTraceToString())
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}