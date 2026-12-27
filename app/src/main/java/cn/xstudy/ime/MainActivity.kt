package cn.xstudy.ime

import android.app.*
import android.os.*
import android.content.*
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlinx.coroutines.*

class MainActivity:Activity(){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val db by lazy {Store.of(this)}
    private lateinit var ui:Ui
    private lateinit var body:LinearLayout
    private var parentPage:(()->Unit)?=null
    private var isHome=false
    private var busy=false
    private var exportBank:String?=null
    private var target:String?=null
    private val queue=ArrayDeque<Uri>()
    private var progress:TextView?=null
    private val ime get()=getSystemService(InputMethodManager::class.java)
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        target=state?.getString("target");exportBank=state?.getString("export")
        home()
    }
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putString("target",target);out.putString("export",exportBank)}
    override fun onResume(){super.onResume();if(isHome&&!busy)home()}
    override fun onDestroy(){scope.cancel();super.onDestroy()}
    @Deprecated("legacy back")
    override fun onBackPressed(){if(!busy)parentPage?.invoke()?:finish()}
    private fun say(s:String){Toast.makeText(this,s,Toast.LENGTH_LONG).show()}
    private fun errorDialog(msg:String){AlertDialog.Builder(this).setTitle("操作未完成").setMessage(msg).setPositiveButton("知道了",null).show()}
    private fun screen(title:String,sub:String="",back:(()->Unit)?=null){
        isHome=back==null;parentPage=back
        ui=Ui(this)
        window.statusBarColor=ui.bg;window.navigationBarColor=ui.bg
        window.decorView.systemUiVisibility=if(ui.night)0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val scroll=ScrollView(this).apply{
            setBackgroundColor(ui.bg);isFillViewport=true
            if(Build.VERSION.SDK_INT>=35)setOnApplyWindowInsetsListener{v,w->
                val p=w.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(p.left,p.top,p.right,p.bottom);w
            }
        }
        body=ui.box().apply{gravity=Gravity.TOP;pad(18,16)}
        scroll.addView(body);setContentView(scroll)
        val nav=ui.box(true)
        if(back!=null)nav.put(ui.button("‹  返回",ui.bg,ui.primary){if(!busy)back()},40,72)
        else nav.put(ui.label("知题  /  本地题库",15,ui.primary,true))
        if(back==null){
            nav.getChildAt(0).layoutParams=LinearLayout.LayoutParams(0,-2,1f)
            nav.put(ui.button("键盘设置",ui.soft,ui.primary){if(!busy)settings()},40,94)
        }
        body.put(nav)
        body.put(ui.label(title,28,ui.ink,true),top=14)
        if(sub.isNotBlank())body.put(ui.label(sub,14,ui.sub),top=6)
    }
    private fun panel(fill:Int=ui.surface)=ui.box().apply{pad(15);background=ui.shape(fill,22);body.put(this,top=15)}
    private fun LinearLayout.caption(s:String){put(ui.label(s,14,ui.sub).apply{pad(0,4)})}
    private fun LinearLayout.heading(s:String){put(ui.label(s,18,ui.ink,true).apply{pad(0,4)})}
    private fun LinearLayout.action(s:String,solid:Boolean=false,f:()->Unit){
        put(ui.button(s,if(solid)ui.primary else ui.soft,if(solid)ui.inverse else ui.primary){if(!busy)f()},48,top=8)
    }
    private fun LinearLayout.pair(a:String,b:String,left:()->Unit,right:()->Unit){
        val row=ui.box(true)
        row.share(ui.button(a,ui.soft,ui.primary){if(!busy)left()})
        row.share(ui.button(b,ui.primary,ui.inverse){if(!busy)right()})
        put(row,top=6)
    }
    private fun input(h:String,s:String="",multi:Boolean=false)=EditText(this).apply{
        hint=h;setText(s);setTextColor(ui.ink);setHintTextColor(ui.sub);textSize=16f
        setSingleLine(!multi);maxLines=if(multi)8 else 1;minHeight=dp(48)
        setBackground(ui.shape(ui.bg,12));pad(10,9)
    }
    private fun confirm(title:String,msg:String,f:()->Unit){
        AlertDialog.Builder(this).setTitle(title).setMessage(msg).setNegativeButton("取消",null)
            .setPositiveButton("确定"){_,_->f()}.show()
    }
    private fun <T> work(message:String,failure:(String)->Unit=::errorDialog,run:()->T,done:(T)->Unit){
        if(busy)return
        busy=true
        val bar=ui.box().apply{pad(20);background=ui.shape(ui.surface,20)}
        progress=ui.label(message,15,ui.ink,true);bar.put(progress!!)
        bar.put(ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{isIndeterminate=true},top=12)
        val d=Dialog(this);d.setCancelable(false);d.setContentView(bar)
        d.window?.setBackgroundDrawableResource(android.R.color.transparent);d.show()
        d.window?.setLayout((resources.displayMetrics.widthPixels*0.82).toInt(),-2)
        scope.launch{
            val result=try {withContext(Dispatchers.IO){runCatching(run)}}
            finally {busy=false;progress=null;if(!isDestroyed)d.dismiss()}
            result.fold(done){failure(it.message?:it.javaClass.simpleName)}
        }
    }
    private fun home(){
        screen("我的题库")
        val ready=ime.enabledInputMethodList.any{it.packageName==packageName}
        val active=Settings.Secure.getString(contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/")==true
        val hero=panel(ui.tint)
        hero.heading(when{active->"知题正在使用";ready->"还差一步，切换到知题";else->"启用知题输入法"})
        hero.caption("在任意普通输入框点「查题库」，输入 lmd 试一试。查询词只留在键盘上。")
        hero.pair("1  启用输入法","2  切换输入法",{startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))},{ime.showInputMethodPicker()})
        val tools=panel()
        tools.heading("本地资料")
        val count=ui.label("正在读取…",15,ui.sub)
        tools.put(count)
        tools.pair("新建题库","批量导入",{newBank()},{chooseBank()})
        tools.pair("全部备份","合并恢复",{export(null)},{pick(null)})
        tools.action("键盘试用与隐私检查"){sandbox()}
        val here=body
        scope.launch{
            try{
                val banks=withContext(Dispatchers.IO){db.banks()}
                if(body!==here)return@launch
                count.text=getString(R.string.totals,banks.size,banks.sumOf{it.count})
                for(bank in banks){
                    val p=panel()
                    p.heading(bank.name)
                    p.put(Switch(this@MainActivity).apply {
                        text=getString(R.string.participate,bank.count)
                        setTextColor(ui.sub);isChecked=bank.enabled;minHeight=dp(44)
                        setOnCheckedChangeListener {_,on->work("正在更新",run={db.enable(bank.name,on)}){home()}}
                    })
                    p.pair("导入到此库","浏览与编辑",{pick(bank.name)},{browse(bank.name)})
                }
                body.action("重新导入内置传感器题库"){seed()}
                body.action("使用说明与开源许可"){updateCenter()}
                body.caption("题库本地储存  ·  更新检查访问 GitHub  ·  卸载前请先备份")
            }catch(e:Exception){if(isActive)errorDialog(e.message?:"数据库初始化失败")}
        }
    }
    private fun seed(){
        work("读取内置资料",run={Formats.json(assets.open("bank.json").bufferedReader().use{it.readText()})}){
            target=Store.SEED;preview(it,"内置传感器资料")
        }
    }
    private fun newBank(){
        val field=EditText(this).apply{hint="题库名称";isSingleLine=true}
        AlertDialog.Builder(this).setTitle("新建题库").setView(field).setNegativeButton("取消",null)
            .setPositiveButton("创建"){_,_->
                val name=field.text.toString().trim()
                if(name.isEmpty())say("请填写名称") else work("正在创建",run={db.create(name)}){home()}
            }.show()
    }
    private fun chooseBank(){
        work("读取题库",run={db.banks().map{it.name}}){banks->
            if(banks.isEmpty()){newBank();return@work}
            AlertDialog.Builder(this).setTitle("导入到哪个题库？").setItems(banks.toTypedArray()){_,i->pick(banks[i])}.show()
        }
    }
    private fun sandbox(){
        screen("试用键盘","选中普通输入框后切换到知题。这里的内容不会保存。",::home)
        val p=panel()
        p.heading("普通输入")
        p.put(input("试试 nihao，或查题库输入 lmd",multi=true),132)
        p.action("切换输入法"){ime.showInputMethodPicker()}
        p.heading("密码输入")
        p.caption("只用测试字符。密码框中应看不到题库和联想词。")
        p.put(input("请勿输入真实密码").apply{inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD})
    }
    private fun browse(name:String,cat:Pair<String,String>?=null,offset:Int=0,query:String=""){
        screen(name,if(query.isEmpty())cat?.toList()?.joinToString(" · ")?:"全部科目与章节" else "关键词  $query",::home)
        val p=panel()
        val search=input("题目、拼音或首字母",query)
        p.put(search)
        p.pair("选择章节","库内检索",{
            work("加载分类",run={db.categories(name)}){cats->
                val labels=listOf("全部") + cats.map{it.toList().filter(String::isNotEmpty).joinToString(" · ").ifEmpty{"未分类"}}
                AlertDialog.Builder(this).setTitle("科目与章节").setItems(labels.toTypedArray()){_,i->browse(name,cats.getOrNull(i-1))}.show()
            }
        },{browse(name,query=search.text.toString())})
        fun reload()=browse(name,cat,offset,query)
        p.pair("导出此库","添加题目",{export(name)},{
            edit(Card("","",subject=cat?.first.orEmpty(),chapter=cat?.second.orEmpty(),bank=name)){c->
                work("正在保存",run={db.save(listOf(c),name,false)}){say(it.toString());reload()}
            }
        })
        val here=body
        scope.launch{
            try{
                val list=withContext(Dispatchers.IO){if(query.isBlank())db.page(name,cat,offset) else db.search(query,bank=name).map{it.card}}
                if(body!==here)return@launch
                if(list.isEmpty())body.caption("暂无题目")
                for(c in if(query.isBlank())list.take(50) else list){
                    val card=panel()
                    card.caption(listOf(c.chapter,c.type).filter(String::isNotBlank).joinToString(" · "))
                    card.heading(c.title())
                    card.put(ui.label(c.answer,15,ui.primary).apply{maxLines=3})
                    card.pair("删除","查看与编辑",{
                        confirm("删除这道题？",c.title()){work("删除中",run={db.delete(c.id)}){reload()}}
                    },{
                        edit(c){v->work("保存中",run={db.save(listOf(v),name)}){reload()}}
                    })
                }
                if(query.isBlank()){
                    if(offset>0)body.action("上一页"){browse(name,cat,offset-50)}
                    if(list.size>50)body.action("下一页"){browse(name,cat,offset+50)}
                }
                body.put(ui.button("删除整个题库",ui.bg,ui.warn){
                    confirm("删除题库「$name」？","其中全部题目将被删除，操作不可撤销。"){work("删除中",run={db.remove(name)}){home()}}
                },48,top=18)
            }catch(e:Exception){if(isActive)errorDialog(e.message?:"加载失败")}
        }
    }
    private fun edit(c:Card,showBank:Boolean=false,done:(Card)->Unit){
        val box=ui.box().apply{pad(14);setBackgroundColor(ui.surface)}
        val inputs=c.cells().mapIndexed{i,v->
            val field=input(Formats.labels[i],v,i<4)
            if(i!=8||showBank){box.caption(Formats.labels[i]);box.put(field)}
            field
        }
        val d=AlertDialog.Builder(this).setView(ScrollView(this).apply{addView(box)})
            .setPositiveButton("保存",null).setNegativeButton("取消",null).show()
        d.getButton(-1).setOnClickListener{
            val s=inputs.map{it.text.toString().trim()}
            val next=Card(s[0],s[1],s[2],s[3],s[4],s[5],s[6],s[7],s[8],c.id)
            if(!next.valid()||next.bank.isBlank()&&showBank)say("请补全题目、答案及目标库")else{d.dismiss();done(next)}
        }
    }
    private fun settings(){
        screen("键盘设置","更改会在下次打开键盘时生效。",::home)
        val look=panel()
        fun select(key:String,title:String,options:List<String>,values:List<Int>,default:Int){
            val idx=values.indexOf(prefs.getInt(key,default)).coerceAtLeast(0)
            look.action(title+"   ·   "+options[idx]){
                AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(options.toTypedArray(),idx){dialog,i->
                    prefs.edit().putInt(key,values[i]).apply();dialog.dismiss();settings()
                }.show()
            }
        }
        look.heading("外观和布局")
        select("theme","外观",listOf("跟随系统","浅色","深色"),listOf(0,1,2),0)
        select("hand","单手布局",listOf("标准","靠左","靠右"),listOf(0,1,2),0)
        select("font","字号",listOf("小","标准","大","特大"),listOf(88,100,110,120),100)
        select("height","按键高度",listOf("紧凑","标准","宽松","加高"),listOf(40,49,55,61),49)
        select("results","答案区高度",listOf("低","标准","高","加高"),listOf(100,164,216,262),164)
        val keys=panel()
        keys.heading("输入习惯")
        fun option(key:String,title:String,default:Boolean){
            keys.put(Switch(this).apply{
                text=title;setTextColor(ui.ink);textSize=16f;isChecked=prefs.getBoolean(key,default)
                setOnCheckedChangeListener{_,v->prefs.edit().putBoolean(key,v).apply()}
            },52)
        }
        option("vibrate","按键振动（遵循系统触感设置）",true)
        option("only","仅显示答案",false)
        option("chinese","默认使用中文拼音",true)
    }
    private fun openUrl(url:String){
        if(url.isBlank()){say("尚未配置项目地址");return}
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { errorDialog("无法打开链接\n$url") }
    }
    private fun checkUpdates(){
        work("正在检查 GitHub 更新",failure={errorDialog(it) },run={GithubUpdates.latest()}){release->
            prefs.edit().putString("last_update_check",System.currentTimeMillis().toString())
                .putString("last_update_tag",release.tag).apply()
            if(GithubUpdates.isNewer(release.tag)){
                AlertDialog.Builder(this).setTitle("发现新版本 ${release.tag}")
                    .setMessage(release.notes)
                    .setNegativeButton("稍后",null)
                    .setPositiveButton("打开下载"){_,_->openUrl(release.apkUrl?:release.pageUrl)}.show()
            }else{
                AlertDialog.Builder(this).setTitle("已经是最新版本")
                    .setMessage("当前版本 ${BuildConfig.VERSION_NAME}\nGitHub 最新版本 ${release.tag}")
                    .setPositiveButton("知道了",null).show()
            }
        }
    }
    private fun showUpdateHistory(){
        val checked=prefs.getString("last_update_check","")
        val tag=prefs.getString("last_update_tag","") ?: ""
        val time=checked?.toLongOrNull()?.let{
            java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))
        }?:"尚未检查"
        AlertDialog.Builder(this).setTitle("更新记录")
            .setMessage("当前版本  ${BuildConfig.VERSION_NAME}\n作者  ${UpdateConfig.AUTHOR}\n上次检查  $time\nGitHub 版本  ${tag.ifBlank{"暂无"}}")
            .setPositiveButton("关闭",null).show()
    }
    private fun updateCenter(){
        screen("更新中心","版本 ${BuildConfig.VERSION_NAME}  ·  作者 ${UpdateConfig.AUTHOR}",::home)
        val actions=panel(ui.tint)
        actions.heading("版本、更新、反馈和项目支持")
        actions.pair("检查更新","更新记录",{checkUpdates()},{showUpdateHistory()})
        actions.pair("项目主页","项目源码",{
            openUrl(GithubUpdates.repositoryUrl())
        },{
            val repo=GithubUpdates.repositoryUrl()
            openUrl(if(repo.isBlank())"" else "$repo/tree/main")
        })
        val author=panel()
        author.heading("作者")
        author.caption(UpdateConfig.AUTHOR)
        author.heading("当前版本")
        author.caption("${BuildConfig.VERSION_NAME}  ·  GitHub Releases 更新")
        val support=panel()
        support.heading("反馈")
        support.caption("更新检查使用 GitHub 公开 Releases 接口。题库和搜索仍保存在本机。遇到问题可以在项目主页提交 Issue。")
        val p=panel()
        p.heading("使用说明和开源许可")
        p.apply{
            heading("如何查题")
            caption("点查题库后可直接打全拼或首字母，也可点拼音候选转成汉字。分词键分隔关键词。点答案输入全文，长按或点展开查看题干、选项和解析。")
            heading("导入文件")
            caption("支持 TXT、CSV、JSON、XLSX、DOCX、文本型 PDF。表头可用题目、答案、选项、解析、科目、章节、题型、题号。纯文本建议用题目：、答案：与解析：分段。只导入可信文件。")
            heading("资料来源")
            caption("内置题库整理自《传感器原理与应用・期末备考复习资料》。公式和答案以原件为准。")
            heading("开源许可")
            caption("Kotlin、Coroutines 与 PdfBox-Android 使用 Apache 2.0。字词数据由 pypinyin 和 jieba 整理。")
            assets.list("licenses").orEmpty().forEach{file->action(file){
                AlertDialog.Builder(this@MainActivity).setTitle(file).setMessage(assets.open("licenses/$file").bufferedReader().use{it.readText()}).setPositiveButton("关闭",null).show()
            }}
        }
    }

    private fun export(bank:String?){
        exportBank=bank
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE);type="application/json"
            putExtra(Intent.EXTRA_TITLE,(bank?:"知题备份")+".json")
        },2)
    }
    private fun pick(bank:String?){
        target=bank;queue.clear()
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
        },1)
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK||data==null)return
        if(requestCode==2){
            val u=data.data?:return
            work("正在导出题库",run={
                val stream=contentResolver.openOutputStream(u,"wt")?:error("文件不可写")
                stream.bufferedWriter().use{db.export(it,exportBank)}
            }){say("已导出 JSON 文件")}
        }else if(requestCode==1){
            val clip=data.clipData
            if(clip==null)data.data?.let(queue::addLast)
            else for(i in 0 until clip.itemCount)queue.addLast(clip.getItemAt(i).uri)
            next()
        }
    }
    private fun next(){
        val uri=queue.removeFirstOrNull()?:return home()
        work("正在解析文件",failure={msg->
            AlertDialog.Builder(this).setTitle("导入失败").setMessage(msg).setCancelable(false).setPositiveButton("继续"){_,_->next()}.show()
        },run={
            val name=Document.name(this,uri)
            try{
                val d=Document.read(this,uri,name)
                require(d.size>0||d.flags.isNotEmpty()){"未识别出题目，请检查正文或表头"}
                d to name
            }catch(e:Exception){error(name+"\n"+(e.message?:e.javaClass.simpleName))}
        }){(d,name)->preview(d,name)}
    }
    private fun preview(d:Draft,name:String,start:Int=0){
        screen("导入预览",name+"  ·  队列剩余 "+queue.size+" 个"){
            confirm("放弃本次导入？","尚未确认的文件不会写入。"){queue.clear();home()}
        }
        fun reload()=preview(d,name,start)
        val top=panel(ui.tint)
        top.heading("共 "+d.size+" 条，已排除 "+d.excluded.size+" 条")
        top.caption("目标  "+(target?:"按原库名合并并恢复检索开关")+"\n"+d.notice)
        top.caption("同一库、科目、章节、题干视为重复。增量更新会替换原答案与解析。")
        top.action("调整字段映射"){mapping(d){preview(d,name)}}
        fun applyRows(update:Boolean){
            work("正在检查记录",failure={s->
                val index=s.toIntOrNull()
                if(index==null)errorDialog(s) else {
                    preview(d,name,index/15*15)
                    errorDialog("第 "+(index+1)+" 条缺少题目、答案或库名。请编辑、调整映射或手动排除。未写入本文件。")
                }
            },run={
                val list=ArrayList<Card>()
                for(i in 0 until d.size)if(i !in d.excluded){
                    val c=d.get(i)
                    if(!c.valid()||target==null && c.bank.isBlank())error(i.toString())
                    list.add(c)
                }
                require(list.isNotEmpty() || target==null && d.flags.isNotEmpty()){"没有可写入的记录"}
                db.save(list,target,update,if(target==null)d.flags else emptyMap()){n->
                    runOnUiThread{progress?.text=getString(R.string.indexing,n,list.size)}
                }
            }){summary->
                AlertDialog.Builder(this).setTitle("已写入本机").setMessage(name+"\n"+summary+"\n手动排除 "+d.excluded.size+" 条")
                    .setCancelable(false).setPositiveButton("继续"){_,_->next()}.show()
            }
        }
        top.pair("跳过重复导入","增量更新",{applyRows(false)},{confirm("更新已有记录？","同一题出现多次时保留最后一条。"){applyRows(true)}})
        top.action("跳过这个文件"){next()}
        fun paging(){
            val r=ui.box(true)
            if(start>0)r.share(ui.button("上一页"){preview(d,name,start-15)})
            if(start+15<d.size)r.share(ui.button("下一页"){preview(d,name,start+15)})
            body.put(r,top=8)
        }
        paging()
        for(i in start until minOf(start+15,d.size)){
            val c=d.get(i)
            val block=panel()
            val status=when{
                i in d.excluded->"已排除"
                !c.valid()||target==null&&c.bank.isBlank()->"信息不全，需要修正"
                else->"待导入"
            }
            block.caption("第 "+(i+1)+" 条   ·   "+status)
            block.put(ui.label(c.detail(),14).apply{maxLines=7})
            block.pair(if(i in d.excluded)"恢复此条" else "排除此条","检查与编辑",{
                if(!d.excluded.add(i))d.excluded.remove(i)
                reload()
            },{
                edit(c,target==null){d.changes[i]=it;d.excluded.remove(i);reload()}
            })
        }
        paging()
    }
    private fun mapping(d:Draft,done:()->Unit){
        val box=ui.box().apply{pad(14);setBackgroundColor(ui.surface)}
        if(d.changes.isNotEmpty())box.caption("已手动编辑的行优先使用编辑结果。")
        val sample=d.rows.firstOrNull()
        val labels=listOf("未映射")+d.columns.mapIndexed{i,col->col+"  ·  "+sample?.getOrNull(i).orEmpty().take(22)}
        val choices=d.mapping.clone()
        val first=CheckBox(this).apply{text="将首行表头也作为数据";setTextColor(ui.ink);isChecked=d.includeHeader;isEnabled=d.changes.isEmpty()&&d.excluded.isEmpty()}
        if(d.header!=null)box.put(first)
        Formats.labels.forEachIndexed{i,label->
            box.caption(label)
            lateinit var button:TextView
            button=ui.button(labels[choices[i]+1]){
                AlertDialog.Builder(this).setTitle("选择"+label+"列").setItems(labels.toTypedArray()){_,n->
                    choices[i]=n-1;button.text=labels[n]
                }.show()
            }
            box.put(button,44)
        }
        AlertDialog.Builder(this).setView(ScrollView(this).apply{addView(box)}).setPositiveButton("应用"){_,_->
            choices.copyInto(d.mapping);d.includeHeader=first.isChecked;done()
        }.setNegativeButton("取消",null).show()
    }
}
