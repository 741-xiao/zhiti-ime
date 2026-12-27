package cn.xstudy.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.*
import android.widget.*

val Context.prefs get()=getSharedPreferences("appearance",Context.MODE_PRIVATE)
fun Context.dp(n:Int)=(n*resources.displayMetrics.density+0.5f).toInt()
class Ui(val c:Context){
    val night=when(c.prefs.getInt("theme",0)){
        1->false
        2->true
        else->c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
    fun tone(day:String,dark:String)=Color.parseColor(if(night)dark else day)
    val bg=tone("#F1F5F4","#101514")
    val surface=tone("#FFFFFF","#212A29")
    val board=tone("#DFE7E6","#151D1C")
    val ink=tone("#142725","#E7F1EF")
    val sub=tone("#536663","#B1C4C1")
    val primary=tone("#006A5E","#80DACA")
    val inverse=tone("#FFFFFF","#00382F")
    val tint=tone("#C5EFE5","#164C43")
    val soft=tone("#DFEBE8","#31423F")
    val warn=tone("#AC3E2C","#FFB4A6")
    val scale=c.prefs.getInt("font",100)/100f
    fun shape(color:Int,r:Int)=GradientDrawable().apply{setColor(color);cornerRadius=c.dp(r).toFloat()}
    fun box(horizontal:Boolean=false)=LinearLayout(c).apply{orientation=if(horizontal)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL}
    fun label(s:String,size:Int=15,color:Int=ink,bold:Boolean=false)=TextView(c).apply{
        text=s;textSize=size*scale;setTextColor(color);if(bold)setTypeface(Typeface.DEFAULT,Typeface.BOLD)
        setLineSpacing(c.dp(2).toFloat(),1f)
    }
    fun button(s:String,fill:Int=tint,color:Int=primary,size:Int=14,r:Int=15,task:()->Unit):TextView=
        label(s,size,color,true).apply{
            gravity=Gravity.CENTER;isSingleLine=true;isHorizontalScrollBarEnabled=false
            background=RippleDrawable(ColorStateList.valueOf(0x33888888),shape(fill,r),null)
            setOnClickListener {task()}
            isFocusable=true
        }
}
fun View.pad(x:Int,y:Int=x){setPadding(context.dp(x),context.dp(y),context.dp(x),context.dp(y))}
fun LinearLayout.put(v:View,h:Int=-2,w:Int=-1,weight:Float=0f,m:Int=0,top:Int=0) {
    fun px(n:Int)=if(n>0)context.dp(n) else n
    addView(v,LinearLayout.LayoutParams(px(w),px(h),weight).apply{setMargins(px(m),px(top+m),px(m),px(m))})
}
fun LinearLayout.share(v:View,h:Int=46,weight:Float=1f,m:Int=3)=put(v,h,0,weight,m)