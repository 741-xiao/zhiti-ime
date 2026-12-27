package cn.xstudy.ime

import android.inputmethodservice.InputMethodService
import android.os.*
import android.text.InputType
import android.text.TextUtils
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlinx.coroutines.*

object Policy {
    fun privateField(t:Int,opts:Int):Boolean {
        val variation=t and InputType.TYPE_MASK_VARIATION
        return t==InputType.TYPE_NULL || opts and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING!=0 ||
            when(t and InputType.TYPE_MASK_CLASS){
                InputType.TYPE_CLASS_TEXT -> variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                InputType.TYPE_CLASS_NUMBER -> variation==InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
    }
}
open class Keyboard:InputMethodService() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val store by lazy {Store.of(this)}
    private lateinit var ui:Ui
    private lateinit var root:LinearLayout
    private lateinit var bar:LinearLayout
    private lateinit var strip:HorizontalScrollView
    private lateinit var letters:LinearLayout
    private lateinit var results:LinearLayout
    private lateinit var list:ScrollView
    private var job:Job?=null
    private var signal:CancellationSignal?=null
    private var secure=false
    private var chinese=true
    private var search=false
    private var upper=false
    private var layout=0
    private var fixed=""
    private var pending=""
    private var choices=emptyList<String>()
    private var hits=emptyList<Hit>()
    private var detail:Card?=null
    private var vibration=true
    private val handler=Handler(Looper.getMainLooper())
    private var deletePressed=false
    private var deleteLong=false
    private var toolbarStructure=""
    private var toolbarMode:TextView?=null
    private var toolbarText:TextView?=null
    private var toolbarOnly:TextView?=null
    private var renderedChoices:List<String>?=null
    private val deleteStart=Runnable {
        if(deletePressed && !deleteLong){
            deleteLong=true
            back()
            handler.postDelayed(repeatDelete,68)
        }
    }
    private val repeatDelete=object:Runnable {
        override fun run(){
            if(deletePressed){back();handler.postDelayed(this,68)}
        }
    }
    override fun onEvaluateFullscreenMode()=false
    override fun onCreateInputView():View {
        root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { v,w->
                if(Build.VERSION.SDK_INT>=30){
                    val b=w.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
                    v.setPadding(b.left,0,b.right,b.bottom)
                }else v.setPadding(w.systemWindowInsetLeft,0,w.systemWindowInsetRight,w.systemWindowInsetBottom)
                w
            }
        }
        draw()
        return root
    }
    private fun clear(){
        job?.cancel();signal?.cancel();handler.removeCallbacks(repeatDelete)
        handler.removeCallbacks(deleteStart);deletePressed=false;deleteLong=false
        fixed="";pending="";choices=emptyList();hits=emptyList();detail=null
    }
    override fun onStartInput(attribute:EditorInfo?,restarting:Boolean) {
        super.onStartInput(attribute,restarting)
        clear();search=false;upper=false
        val t=attribute?.inputType?:0
        secure=Policy.privateField(t,attribute?.imeOptions?:0)
        chinese=!secure && prefs.getBoolean("chinese",true)
        layout=if(t and InputType.TYPE_MASK_CLASS in listOf(InputType.TYPE_CLASS_NUMBER,InputType.TYPE_CLASS_PHONE,InputType.TYPE_CLASS_DATETIME))1 else 0
        if(::root.isInitialized)draw()
    }
    override fun onStartInputView(info:EditorInfo?,restarting:Boolean){
        super.onStartInputView(info,restarting)
        if(::root.isInitialized)draw()
    }
    override fun onFinishInputView(finishingInput:Boolean){clear();search=false;super.onFinishInputView(finishingInput)}
    override fun onFinishInput(){clear();search=false;super.onFinishInput()}
    override fun onDestroy(){clear();scope.cancel();super.onDestroy()}

    // The touch listener only stops auto-repeat. Returning false leaves clicks to TextView.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun draw(){
        ui=Ui(this);vibration=prefs.getBoolean("vibrate",true)
        toolbarStructure="";toolbarMode=null;toolbarText=null;toolbarOnly=null;renderedChoices=null
        root.removeAllViews();root.setBackgroundColor(ui.board)
        val short=resources.configuration.orientation==2
        val hand=if(short)0 else prefs.getInt("hand",0)
        val body=ui.box()
        val wrap=ui.box(true)
        val gap=if(hand==0)0f else 0.18f
        fun expand()=ui.button("↔",ui.board,ui.primary,20){
            prefs.edit().putInt("hand",0).apply();draw()
        }
        if(hand==2)wrap.share(expand(),100,gap)
        wrap.share(body,-2,1f-gap,0)
        if(hand==1)wrap.share(expand(),100,gap)
        root.put(wrap)
        bar=ui.box(true);body.put(bar,if(short)34 else 42)
        list=ScrollView(this)
        results=ui.box();list.addView(results)
        val cap=if(short)82 else minOf(prefs.getInt("results",164),resources.configuration.screenHeightDp/3)
        body.put(list,cap)
        list.visibility=if(search&&!secure)View.VISIBLE else View.GONE
        strip=HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false}
        letters=ui.box(true);strip.addView(letters)
        body.put(strip,if(short)32 else 40)
        val height=if(short)33 else prefs.getInt("height",49)
        val rows=when(layout) {
            1->listOf("1234567890","@#￥%&-+()","!?/.:;,")
            2->listOf("~\u0060|•√π÷×±=","$€^_[]{}\\","<>\"'：；…")
            else->listOf("qwertyuiop","asdfghjkl","zxcvbnm")
        }
        rows.forEachIndexed{n,text->
            val row=ui.box(true)
            if(n==1)row.pad((resources.configuration.screenWidthDp/20).coerceAtMost(28),0)
            if(n==2)row.share(key(if(layout!=0)"#+=" else if(upper)"⇧•" else "⇧",1){
                if(layout==0)upper=!upper else layout=3-layout
                draw()
            },height,1.45f,2)
            text.forEach{c->
                val v=if(upper && layout==0)c.uppercase() else c.toString()
                row.share(key(v){type(v)},height,1f,2)
            }
            if(n==2)row.share(key("⌫",1){back()}.apply{
                contentDescription="删除"
                setOnTouchListener{v,e->
                    when(e.actionMasked){
                        MotionEvent.ACTION_DOWN->{
                            deletePressed=true;deleteLong=false
                            handler.removeCallbacks(deleteStart);handler.removeCallbacks(repeatDelete)
                            handler.postDelayed(deleteStart,ViewConfiguration.getLongPressTimeout().toLong())
                            true
                        }
                        MotionEvent.ACTION_UP->{
                            val wasLong=deleteLong
                            handler.removeCallbacks(deleteStart);handler.removeCallbacks(repeatDelete)
                            deletePressed=false;deleteLong=false
                            if(!wasLong)v.performClick()
                            true
                        }
                        MotionEvent.ACTION_CANCEL->{
                            handler.removeCallbacks(deleteStart);handler.removeCallbacks(repeatDelete)
                            deletePressed=false;deleteLong=false
                            true
                        }
                        else->true
                    }
                }
            },height,1.45f,2)
            body.put(row)
        }
        val bottom=ui.box(true)
        fun add(t:String,w:Float,style:Int=1,act:()->Unit)=bottom.share(key(t,style,act),height,w,2)
        add(if(layout==0)"123" else "ABC",1.5f){layout=if(layout==0)1 else 0;draw()}
        add(if(chinese)"中" else "英",1f){
            if(!secure){
                if(search)fixed+=pending else commit(pending)
                pending="";chinese=!chinese;prefs.edit().putBoolean("chinese",chinese).apply();refresh()
                draw()
            }else picker()
        }
        val comma=if(chinese)"，" else ","
        val period=if(chinese)"。" else "."
        add(comma,0.88f,0){type(comma)}
        add(if(search)"分词" else "空格",3.5f,0){
            when {
                search->{fixed=(fixed+pending).trimEnd()+" ";pending="";refresh()}
                pending.isNotEmpty()->choices.firstOrNull()?.let{choose(it)}?:run{commit(pending);pending="";refresh()}
                else->commit(" ")
            }
        }
        add(period,0.88f,0){type(period)}
        add(if(search)"清空" else actionLabel(),1.7f,2){
            when {
                search->{clear();refresh()}
                pending.isNotEmpty()->{commit(pending);pending="";refresh()}
                !sendDefaultEditorAction(true)->sendKeyChar('\n')
            }
        }
        body.put(bottom)
        toolbar();suggestions();renderHits()
    }
    private fun actionLabel()=when((currentInputEditorInfo?.imeOptions?:0) and EditorInfo.IME_MASK_ACTION){
        EditorInfo.IME_ACTION_SEND->"发送"
        EditorInfo.IME_ACTION_GO->"前往"
        EditorInfo.IME_ACTION_SEARCH->"搜索"
        EditorInfo.IME_ACTION_NEXT->"下项"
        EditorInfo.IME_ACTION_DONE->"完成"
        else->"回车"
    }
    private fun key(t:String,style:Int=0,act:()->Unit)=ui.button(t,
        when(style){0->ui.surface;1->ui.soft;else->ui.primary},if(style==2)ui.inverse else ui.ink,
        if(t.length==1 && style==0)20 else if(t.length>2)13 else 16,9){
        if(vibration)root.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        act()
    }
    private fun picker(){getSystemService(InputMethodManager::class.java).showInputMethodPicker()}
    private fun toolbar(){
        val structure="$secure|$search"
        if(toolbarStructure!=structure){
            bar.removeAllViews()
            toolbarStructure=structure
            toolbarMode=null;toolbarText=null;toolbarOnly=null
            if(!secure)toolbarMode=ui.button(if(search)"普通输入" else "查题库",ui.primary,ui.inverse,14,18){
                clear();search=!search;layout=0;upper=false;draw()
            }.also{bar.put(it,34,81,m=3)}
            toolbarText=ui.label("",14,if(search)ui.primary else ui.sub,true).apply{
                isSingleLine=true;ellipsize=TextUtils.TruncateAt.START;gravity=Gravity.CENTER_VERTICAL
            }.also{bar.share(it,32,1f,4)}
            if(search)toolbarOnly=ui.button(if(prefs.getBoolean("only",false))"详" else "简",ui.soft,ui.primary){
                prefs.edit().putBoolean("only",!prefs.getBoolean("only",false)).apply();toolbar();renderHits()
            }.also{bar.put(it,30,36,m=2)}
            bar.put(ui.button("切换",ui.board,ui.primary){picker()},32,48)
            bar.put(ui.button("⌄",ui.board,ui.ink,20){requestHideSelf(0)}.apply{contentDescription="收起键盘"},32,34)
        }
        toolbarMode?.text=if(search)"普通输入" else "查题库"
        toolbarOnly?.text=if(prefs.getBoolean("only",false))"详" else "简"
        val text=when{
            secure->"隐私输入 · 联想已关闭"
            search->(fixed+pending).ifEmpty{"输入关键词或首字母"}
            pending.isNotEmpty()->pending
            chinese->"知题  ·  拼音"
            else->"知题  ·  English"
        }
        toolbarText?.text=text
        toolbarText?.setTextColor(if(search)ui.primary else ui.sub)
    }
    private fun commit(s:String):Boolean {
        if(s.isEmpty())return false
        return currentInputConnection?.commitText(s,1)==true
    }
    private fun type(s:String){
        when{
            !secure && (chinese||search) && s[0] in 'a'..'z' && pending.length<64->pending+=s
            search->{fixed+=pending+s;pending=""}
            else->{commit(pending+s);pending=""}
        }
        if(upper){upper=false;draw()}
        if(!secure)refresh()
    }
    private fun back(){
        when {
            pending.isNotEmpty()->pending=pending.dropLast(1)
            fixed.isNotEmpty()->fixed=fixed.dropLast(1)
            search->return
            else->{sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);return}
        }
        refresh()
    }
    private fun choose(s:String){
        if(secure||pending.isEmpty())return
        val n=store.lexicon.consumed(pending,s)
        if(search)fixed+=s else commit(s)
        pending=pending.drop(n)
        refresh()
    }
    private fun refresh(){
        job?.cancel();signal?.cancel();visibleCount=12;detail=null;hits=emptyList()
        toolbar()
        val q=fixed+pending
        if(secure||q.isBlank()){
            if(q.isBlank()){choices=emptyList();suggestions()}
            if(search)renderHits()
            return
        }
        val key=pending
        val token=CancellationSignal();signal=token
        val asking=search
        job=scope.launch{
            try {
                if(asking){
                    delay(24)
                    hits=withContext(Dispatchers.IO){store.search(q,token)}
                    renderHits()
                }
                if(key.isNotEmpty()){
                    choices=withContext(Dispatchers.Default){store.lexicon.get(key)}
                    suggestions()
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){if(!token.isCanceled)Toast.makeText(this@Keyboard,"加载失败，请打开知题检查题库",Toast.LENGTH_SHORT).show()}
        }
    }
    private fun suggestions(){
        if(renderedChoices==choices && strip.visibility==if(choices.isEmpty()||secure)View.GONE else View.VISIBLE)return
        renderedChoices=choices.toList()
        letters.removeAllViews()
        strip.visibility=if(choices.isEmpty()||secure)View.GONE else View.VISIBLE
        for(word in choices)letters.put(ui.button(word,ui.board,ui.ink,17){choose(word)}.apply{pad(12,2)},-1,-2)
        strip.scrollTo(0,0)
    }
    private fun answer(c:Card){
        if(!secure && search && c in hits.map{it.card}){
            if(commit(c.answer)){clear();search=false;draw()}
            else Toast.makeText(this,"当前输入框未接受答案",Toast.LENGTH_SHORT).show()
        }
    }
    private fun renderHits(){
        results.removeAllViews()
        if(!search||secure)return
        list.scrollTo(0,0)
        val only=prefs.getBoolean("only",false)
        detail?.let {c->
            val row=ui.box(true)
            row.share(ui.button("返回结果"){detail=null;renderHits()},36)
            row.share(ui.button("输入完整答案",ui.primary,ui.inverse){answer(c)},36)
            results.put(row)
            results.put(ui.label(c.detail(),15).apply{pad(12);background=ui.shape(ui.surface,12)},m=3)
            return
        }
        if(hits.isEmpty()){
            val tip=if((fixed+pending).isBlank())"试试 lmd 或 chuanganqi\n点选答案输入，长按查看解析\n分词键可组合多个关键词" else "暂无匹配，试试缩短关键词"
            results.put(ui.label(tip,14,ui.sub).apply{gravity=Gravity.CENTER;pad(8,14)})
        }
        for(hit in hits.take(visibleCount)){
            val c=hit.card
            val row=ui.box(true).apply{background=ui.shape(ui.surface,12);pad(9,6)}
            val col=ui.box()
            if(!only)col.put(ui.label((if(hit.approx)"近似 · " else "")+c.title(),13,ui.sub).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END})
            col.put(ui.label(c.answer,16,ui.primary,true).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END})
            if(!only && c.explanation.isNotBlank())col.put(ui.label(c.explanation,12,ui.sub).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
            row.share(col,-2,1f,0)
            fun expand(){detail=c;renderHits()}
            row.put(ui.button("展开",ui.surface,ui.primary,13){expand()},38,44)
            row.setOnClickListener{answer(c)}
            row.setOnLongClickListener{expand();true}
            results.put(row,m=2)
        }
        if(hits.size>visibleCount)results.put(ui.button("加载更多"){val y=list.scrollY;visibleCount+=12;renderHits();list.post{list.scrollTo(0,y)}},40)
    }
    private var visibleCount=12
}
