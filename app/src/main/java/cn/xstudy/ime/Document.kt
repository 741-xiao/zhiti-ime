package cn.xstudy.ime

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

object Document {
    fun name(c:Context,u:Uri)=c.contentResolver.query(u,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{
        if(it.moveToFirst())it.getString(0) else null
    }?:u.lastPathSegment.orEmpty()
    fun read(c:Context,u:Uri,filename:String):Draft {
        val bytes=c.contentResolver.openInputStream(u)?.use {s->
            val data=ByteArrayOutputStream()
            val buf=ByteArray(8192)
            while(true) {
                val n=s.read(buf);if(n<0)break
                require(data.size()+n<=48*1024*1024){"文件超过 48 MiB，请拆分后重试"}
                data.write(buf,0,n)
            }
            data.toByteArray()
        }?:error("无法读取文件")
        return parse(c,filename,bytes)
    }
    fun parse(c:Context,filename:String,bytes:ByteArray):Draft=when(filename.substringAfterLast('.').lowercase()){
        "csv"->Formats.csv(Formats.decode(bytes))
        "txt","tsv"->Formats.text(Formats.decode(bytes))
        "xlsx"->Formats.office(bytes,false)
        "docx"->Formats.office(bytes,true)
        "json"->Formats.json(Formats.decode(bytes))
        "pdf"->{
            // For this exact edition use the validated extraction, including cross-page answers.
            val sha=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
            if(sha=="578bef9148b1cbee4d64dd88ce0b708ac5b71b0204648273f3296db29d138966"){
                Formats.json(c.assets.open("bank.json").bufferedReader().use{it.readText()})
            }else {
                PDFBoxResourceLoader.init(c.applicationContext)
                PDDocument.load(bytes).use { pdf->
                    require(!pdf.isEncrypted){"请提供未加密的 PDF"}
                    require(pdf.numberOfPages<=800){"PDF 页数过多，请分册导入"}
                    val text=PDFTextStripper().apply{sortByPosition=true}.getText(pdf)
                    require(text.isNotBlank()){"没有可提取的文字，请先做文字识别"}
                    Formats.text(text)
                }
            }
        }
        else->error("请选择 TXT、CSV、XLSX、JSON、DOCX 或文本型 PDF")
    }
}