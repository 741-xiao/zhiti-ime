package cn.xstudy.ime

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.CancellationSignal
import android.util.LruCache
import java.io.Writer
import org.json.JSONObject

data class Bank(val name:String,val enabled:Boolean,val count:Int)
data class Summary(val added:Int,val updated:Int,val unchanged:Int) {
    override fun toString()="新增 $added 道，更新 $updated 道，重复 $unchanged 道"
}
class Store private constructor(ctx:Context):SQLiteOpenHelper(ctx,"zhiti.db",null,1) {
    companion object {
        @Volatile private var instance:Store?=null
        fun of(c:Context)=instance ?: synchronized(this){
            instance ?: Store(c.applicationContext).also{ instance=it }
        }
        const val SEED="传感器原理与应用"
        const val COL="question,answer,options,explanation,subject,chapter,type,number,bank"
    }
    private val assets=ctx.assets
    private val cache=LruCache<String,List<Hit>>(24)
    @Volatile private var revision=0L
    val roman by lazy { Roman(assets.open("han.txt")) }
    val lexicon by lazy { Lexicon(assets.open("words.txt")) }
    init { setWriteAheadLoggingEnabled(true) }
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE banks(name TEXT PRIMARY KEY,enabled INTEGER NOT NULL DEFAULT 1)")
        db.execSQL("CREATE TABLE cards(id INTEGER PRIMARY KEY,$COL,raw TEXT,py TEXT,abbr TEXT, UNIQUE(bank,subject,chapter,question))")
        db.execSQL("CREATE VIRTUAL TABLE terms USING fts4(grams, tokenize=simple)")
        db.execSQL("CREATE INDEX catalog ON cards(bank,id)")
        db.execSQL("CREATE INDEX chapters ON cards(bank,chapter,id)")
        db.execSQL("CREATE TRIGGER drop_terms AFTER DELETE ON cards BEGIN DELETE FROM terms WHERE docid=old.id; END")
        val list=Formats.json(assets.open("bank.json").bufferedReader().use { it.readText() }).cards()
        merge(db,list,SEED,false)
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int)=error("数据库版本不兼容 $oldVersion")
    private fun <T> write(job:(SQLiteDatabase)->T):T {
        val db=writableDatabase
        db.beginTransactionNonExclusive()
        try {return job(db).also { db.setTransactionSuccessful() }}
        finally {db.endTransaction();revision++;cache.evictAll()}
    }
    fun banks()=readableDatabase.rawQuery("SELECT name,enabled,(SELECT count(*) FROM cards WHERE bank=name) FROM banks ORDER BY rowid",null).use {
        buildList { while(it.moveToNext()) add(Bank(it.getString(0),it.getInt(1)!=0,it.getInt(2))) }
    }
    fun categories(bank:String)=readableDatabase.rawQuery("SELECT DISTINCT subject,chapter FROM cards WHERE bank=? ORDER BY subject,chapter",arrayOf(bank)).use{
        buildList {while(it.moveToNext())add(it.getString(0) to it.getString(1))}
    }
    fun create(name:String)=write{ require(name.isNotBlank());it.execSQL("INSERT INTO banks(name) VALUES(?)",arrayOf(name)) }
    fun enable(name:String,on:Boolean)=write{it.execSQL("UPDATE banks SET enabled=? WHERE name=?",arrayOf<Any>(if(on)1 else 0,name))}
    fun remove(bank:String)=write{
        it.delete("cards","bank=?",arrayOf(bank)); it.delete("banks","name=?",arrayOf(bank))
    }
    fun delete(id:Long)=write { it.delete("cards","id=?",arrayOf(id.toString())) }
    private fun Cursor.card()=Card(getString(0),getString(1),getString(2),getString(3),getString(4),getString(5),getString(6),getString(7),getString(8),getLong(9))
    fun page(bank:String,cat:Pair<String,String>?,offset:Int):List<Card> {
        val where=if(cat==null) "" else " AND subject=? AND chapter=?"
        val args=if(cat==null) arrayOf(bank) else arrayOf(bank,cat.first,cat.second)
        return readableDatabase.rawQuery("SELECT $COL,id FROM cards WHERE bank=?$where ORDER BY id LIMIT 51 OFFSET $offset",args).use {
            buildList {while(it.moveToNext())add(it.card())}
        }
    }
    fun search(query:String,signal:CancellationSignal=CancellationSignal(),bank:String?=null):List<Hit> {
        val k="$revision|"+bank?.length+"|$bank|$query"
        cache.get(k)?.let{return it}
        val db=readableDatabase
        val enabled=if(bank==null) "bank IN (SELECT name FROM banks WHERE enabled=1)" else "bank=?"
        val hits=Search.run(query,roman){expr,n,accept->
            val args=if(bank==null) arrayOf(expr) else arrayOf(expr,bank)
            db.rawQuery("SELECT $COL,id,raw,py,abbr FROM terms CROSS JOIN cards ON cards.id=terms.docid WHERE terms MATCH ? AND $enabled LIMIT $n",args,signal).use {
                while(it.moveToNext()){
                    signal.throwIfCanceled()
                    accept(it.card(),Indexed(it.getString(10),it.getString(11),it.getString(12),""))
                }
            }
        }
        signal.throwIfCanceled()
        cache.put(k,hits)
        return hits
    }
    fun save(rows:List<Card>,target:String?,overwrite:Boolean=true,states:Map<String,Boolean> = emptyMap(),progress:(Int)->Unit={}):Summary=write {db->
        for((name,on) in states) {
            require(name.isNotBlank())
            db.execSQL("INSERT OR IGNORE INTO banks(name) VALUES(?)",arrayOf(name))
            db.execSQL("UPDATE banks SET enabled=? WHERE name=?",arrayOf<Any>(if(on)1 else 0,name))
        }
        merge(db,rows,target,overwrite,progress)
    }
    private fun merge(db:SQLiteDatabase,rows:List<Card>,target:String?,overwrite:Boolean,progress:(Int)->Unit={}):Summary {
        var added=0; var changed=0; var skipped=0
        val banks=mutableSetOf<String>()
        db.compileStatement("INSERT INTO cards($COL,raw,py,abbr,id) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)").use { put ->
            db.compileStatement("INSERT INTO terms(docid,grams) VALUES(?,?)").use { fts ->
                for((i,row) in rows.withIndex()) {
                    val bank=target ?: row.bank
                    require(row.valid() && bank.isNotBlank()) {"记录缺少题目、答案或题库名，索引 $i"}
                    if(banks.add(bank)) db.execSQL("INSERT OR IGNORE INTO banks(name) VALUES(?)",arrayOf(bank))
                    val c=row.copy(bank=bank)
                    val existing=db.rawQuery("SELECT $COL,id FROM cards WHERE bank=? AND subject=? AND chapter=? AND question=?",
                        arrayOf(bank,c.subject,c.chapter,c.question)).use {if(it.moveToFirst())it.card() else null}
                    if(c.id>0 && existing!=null && existing.id!=c.id) error("同一分类已有这道题")
                    val id=if(c.id>0)c.id else existing?.id ?: 0L
                    if(i%100==0)progress(i)
                    if(existing!=null && (!overwrite || existing==c.copy(id=id))){skipped++;continue}
                    if(id!=0L){ db.delete("cards","id=?",arrayOf(id.toString()));changed++ }else added++
                    val index=Search.index(c,roman)
                    (c.cells()+listOf(index.raw,index.py,index.abbr)).forEachIndexed { j,v->put.bindString(j+1,v) }
                    if(id==0L)put.bindNull(13) else put.bindLong(13,id)
                    val key=put.executeInsert()
                    fts.bindLong(1,key);fts.bindString(2,index.grams);fts.executeInsert()
                }
            }
        }
        progress(rows.size)
        return Summary(added,changed,skipped)
    }
    fun export(w:Writer,bank:String?) {
        val flags=JSONObject()
        banks().filter{bank==null || bank==it.name}.forEach{ flags.put(it.name,it.enabled) }
        w.append("{\"version\":1,\"banks\":$flags,\"questions\":[")
        val where=if(bank==null) "" else " WHERE bank=?"
        readableDatabase.rawQuery("SELECT $COL,id FROM cards$where ORDER BY id",bank?.let{arrayOf(it)}).use{cur->
            while(cur.moveToNext()) {
                val json=JSONObject()
                cur.card().cells().forEachIndexed { i,s->json.put(Formats.names[i],s) }
                if(!cur.isFirst)w.append(',')
                w.append(json.toString())
            }
        }
        w.append("]}")
    }
}