package com.olgun.tansiyon

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.ClipData
import androidx.core.content.FileProvider
import java.io.File
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.view.*
import android.widget.*
import android.graphics.drawable.GradientDrawable
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import java.io.OutputStream
import kotlin.math.*

class MainActivity : Activity() {
    data class Reading(val id: String, val time: Long, val sys: Int, val dia: Int, val pulse: Int)
    private val blue = Color.rgb(23,69,128)
    private val red = Color.rgb(190,38,38)
    private val green = Color.rgb(21,128,61)
    private val ink = Color.rgb(30,41,59)
    private val pale = Color.rgb(241,245,249)
    private val readings = mutableListOf<Reading>()
    private var period = 0
    private lateinit var body: LinearLayout
    private val dateFmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr","TR"))
    private val shortFmt = SimpleDateFormat("dd.MM HH:mm", Locale("tr","TR"))
    private val prefs by lazy { getSharedPreferences("readings", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        period = savedInstanceState?.getInt("period") ?: 0
        val array = runCatching { JSONArray(prefs.getString("data","[]")) }.getOrElse { JSONArray() }
        for (i in 0 until array.length()) runCatching {
            val r = array.getJSONObject(i)
            readings.add(Reading(r.getString("id"),r.getLong("time"),r.getInt("sys"),r.getInt("dia"),r.getInt("pulse")))
        }
        render()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("period", period)
    }
    private fun save() {
        val array=JSONArray()
        readings.forEach { r -> array.put(JSONObject().put("id",r.id).put("time",r.time).put("sys",r.sys).put("dia",r.dia).put("pulse",r.pulse)) }
        prefs.edit().putString("data",array.toString()).apply()
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).roundToInt()
    private fun bg(c:Int,r:Int=10)=GradientDrawable().apply { setColor(c); cornerRadius=dp(r).toFloat() }
    private fun framed(c:Int=Color.WHITE,r:Int=6)=bg(c,r).apply { setStroke(dp(1).coerceAtLeast(1),Color.BLACK) }
    private fun framedGroup()=column().apply {
        background=framed()
        setPadding(dp(7),dp(4),dp(7),dp(7))
    }
    private fun exportButton(s:String,click:()->Unit)=button(s,click=click).apply {
        backgroundTintList=null
        background=framed(Color.rgb(200,230,201))
        setTextColor(Color.BLACK)
    }
    private fun txt(s:String, size:Float=14f, color:Int=ink, bold:Boolean=false)=TextView(this).apply {
        text=s; textSize=size; setTextColor(color); if(bold) setTypeface(null,Typeface.BOLD)
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private fun button(s:String, primary:Boolean=false, click:()->Unit)=Button(this).apply {
        text=s; isAllCaps=false; textSize=14f; setTextColor(if(primary) Color.WHITE else blue)
        background=bg(if(primary) blue else pale); minHeight=dp(44); minimumHeight=dp(44)
        setPadding(dp(8),0,dp(8),0); setOnClickListener { click() }
    }
    private fun LinearLayout.addBlock(v:View,h:Int=-2, margin:Int=6) {
        addView(v,LinearLayout.LayoutParams(-1,if(h<0) h else dp(h)).apply { topMargin=dp(margin) })
    }
    private fun LinearLayout.weight(v:View) { addView(v,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(4) }) }
    private fun filtered():List<Reading> {
        val cal=Calendar.getInstance()
        val start=when(period) {
            1 -> { cal.set(Calendar.HOUR_OF_DAY,0);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);cal.timeInMillis }
            2 -> { cal.add(Calendar.DAY_OF_YEAR,-7);cal.timeInMillis }
            3 -> { cal.add(Calendar.MONTH,-1);cal.timeInMillis }
            else -> Long.MIN_VALUE
        }
        return readings.filter { it.time>=start }.sortedByDescending { it.time }
    }
    private fun render() {
        val root=column().apply { setBackgroundColor(Color.WHITE); setPadding(dp(12),dp(8),dp(12),dp(6)) }
        root.setOnApplyWindowInsetsListener { v,i ->
            @Suppress("DEPRECATION")
            v.setPadding(dp(12)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(12)+i.systemWindowInsetRight,dp(6)+i.systemWindowInsetBottom)
            i
        }
        val header=txt("Tansiyon Takip",22f,Color.WHITE,true).apply { gravity=Gravity.CENTER; background=bg(Color.BLACK) }
        root.addBlock(header,52,0)
        val scroll=ScrollView(this).apply { isFillViewport=false }
        body=column().apply { setPadding(0,dp(6),0,dp(8)) }
        scroll.addView(body); root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        root.requestApplyInsets()
        val latestGroup=framedGroup()
        body.addBlock(latestGroup)
        val last=readings.maxByOrNull { it.time }
        latestGroup.addBlock(txt(last?.let { "Son ölçüm • "+dateFmt.format(Date(it.time)) } ?: "Henüz ölçüm yok",13f,Color.DKGRAY))
        val values=row()
        listOf(Triple("Büyük",last?.sys,red),Triple("Küçük",last?.dia,blue),Triple("Nabız",last?.pulse,green)).forEach { (name,value,color) ->
            val card=column().apply { background=bg(pale); setPadding(dp(4),dp(8),dp(4),dp(8)); gravity=Gravity.CENTER }
            card.addView(txt(name,13f).apply { gravity=Gravity.CENTER })
            card.addView(txt(value?.toString() ?: "—",26f,color,true).apply { gravity=Gravity.CENTER })
            card.addView(txt(if(name=="Nabız") "atım/dk" else "mmHg",11f).apply { gravity=Gravity.CENTER })
            values.weight(card)
        }
        latestGroup.addBlock(values)
        latestGroup.addBlock(button("+ Ölçüm Ekle",true){ edit(null) }.apply { backgroundTintList=null; background=bg(red) })
        val tableGroup=framedGroup()
        body.addBlock(tableGroup,margin=8)
        val choices=Spinner(this)
        choices.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Tümü","Bugün","Son 7 gün","Son 1 ay"))
        choices.setSelection(period)
        choices.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent:AdapterView<*>?) {}
            override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) { if(period!=position){ period=position; render() } }
        }
        val data=filtered()
        tableGroup.addBlock(txt("Ölçüm Tablosu",16f,ink,true).apply { gravity=Gravity.CENTER; background=bg(Color.rgb(187,222,251),4) },38)
        val tableHead=row().apply { background=bg(Color.rgb(219,234,254),4) }
        listOf("Tarih / Saat","Büyük","Küçük","Nabız").forEachIndexed { i,s ->
            tableHead.addView(txt(s,12f,ink,true).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,dp(38),if(i==0) 2f else 1f))
        }
        tableGroup.addBlock(tableHead)
        if(data.isEmpty()) tableGroup.addBlock(txt("Henüz bu dönem için kayıt yok. Ölçüm Ekle ile başlayın.",14f,Color.DKGRAY))
        data.forEachIndexed { i,r ->
            val line=row().apply {
                setBackgroundColor(if(i%2==0) pale else Color.WHITE)
                contentDescription=dateFmt.format(Date(r.time))+", büyük "+r.sys+", küçük "+r.dia+", nabız "+r.pulse+". Düzenlemek için dokunun."
                setOnClickListener { AlertDialog.Builder(this@MainActivity).setTitle("Ölçüm").setItems(arrayOf("Düzenle","Sil")) { _,which -> if(which==0) edit(r) else remove(r) }.show() }
            }
            listOf(shortFmt.format(Date(r.time)),r.sys.toString(),r.dia.toString(),r.pulse.toString()).forEachIndexed { j,s ->
                line.addView(txt(s,13f,listOf(ink,red,blue,green)[j],j!=0).apply { gravity=Gravity.CENTER },LinearLayout.LayoutParams(0,dp(46),if(j==0) 2f else 1f))
            }
            tableGroup.addBlock(line,46,1)
        }
        val averages=row().apply { background=bg(Color.rgb(226,232,240),4) }
        fun average(points:List<Int>)=if(points.isEmpty()) "—" else String.format(Locale("tr","TR"),"%.1f",points.average())
        listOf("Ortalama",average(data.map{it.sys}),average(data.map{it.dia}),average(data.map{it.pulse})).forEachIndexed { j,s ->
            averages.addView(txt(s,13f,listOf(ink,red,blue,green)[j],true).apply { gravity=Gravity.CENTER },LinearLayout.LayoutParams(0,dp(38),if(j==0) 2f else 1f))
        }
        tableGroup.addBlock(averages,38,1)
        val tableFooter=row()
        val editHint=txt("Düzenlemek veya silmek için ölçüme dokunun.",12f,Color.DKGRAY).apply {
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
        }
        tableFooter.addView(editHint,LinearLayout.LayoutParams(0,-1,1f).apply { marginEnd=dp(4) })
        choices.gravity=Gravity.END or Gravity.CENTER_VERTICAL
        tableFooter.addView(choices,LinearLayout.LayoutParams(dp(112),-1))
        tableGroup.addBlock(tableFooter,48,2)
        val graphGroup=framedGroup()
        body.addBlock(graphGroup,margin=12)
        val graphBand=txt("Ölçüm Grafiği",16f,ink,true).apply { gravity=Gravity.CENTER; background=bg(Color.rgb(187,222,251),4) }
        graphGroup.addBlock(graphBand,38,0)
        graphGroup.addBlock(Plot(data.reversed()),210)
        val shareRow=row().apply { gravity=Gravity.CENTER }
        shareRow.addView(exportButton("PDF"){ sharePdf() },LinearLayout.LayoutParams(dp(160),dp(44)))
        body.addBlock(shareRow,margin=12)
        val signature=txt("Muhammed Yusuf OLGUN",12f,Color.rgb(190,190,190)).apply { gravity=Gravity.CENTER }
        body.addBlock(signature,24,0)
    }
    private fun remove(r:Reading) {
        AlertDialog.Builder(this).setTitle("Ölçümü sil?").setMessage(dateFmt.format(Date(r.time))+" kaydı kalıcı olarak silinecek.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Sil"){_,_->readings.removeAll{it.id==r.id}; save();render()}.show()
    }
    private fun edit(r:Reading?) {
        val form=column().apply { setPadding(dp(20),dp(8),dp(20),0) }
        val cal=Calendar.getInstance().apply { timeInMillis=r?.time ?: System.currentTimeMillis() }
        val date=button(dateFmt.format(cal.time)){ }
        date.setOnClickListener {
            DatePickerDialog(this,{_,y,m,d->
                cal.set(y,m,d)
                TimePickerDialog(this,{_,hh,mm->cal.set(Calendar.HOUR_OF_DAY,hh);cal.set(Calendar.MINUTE,mm);date.text=dateFmt.format(cal.time)},cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE),true).show()
            },cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH)).show()
        }
        form.addBlock(date)
        fun entry(label:String,value:Int?):EditText {
            form.addBlock(txt(label,13f,blue,true))
            return EditText(this).apply {
                inputType=android.text.InputType.TYPE_CLASS_NUMBER
                setSingleLine(true); hint="Değer girin"; if(value!=null)setText(value.toString())
                form.addBlock(this)
            }
        }
        val sys=entry("Büyük tansiyon (mmHg)",r?.sys)
        val dia=entry("Küçük tansiyon (mmHg)",r?.dia)
        val pulse=entry("Nabız (atım/dk)",r?.pulse)
        val dialog=AlertDialog.Builder(this).setTitle(if(r==null)"Yeni ölçüm" else "Ölçümü düzenle")
            .setView(ScrollView(this).apply{addView(form)}).setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet",null).create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val s=sys.text.toString().toIntOrNull(); val d=dia.text.toString().toIntOrNull(); val p=pulse.text.toString().toIntOrNull()
            if(s==null || s<=0 || s>999){sys.error="1–999 arasında değer girin";return@setOnClickListener}
            if(d==null || d<=0 || d>999){dia.error="1–999 arasında değer girin";return@setOnClickListener}
            if(p==null || p<=0 || p>999){pulse.error="1–999 arasında değer girin";return@setOnClickListener}
            if(s<=d){sys.error="Büyük tansiyon küçük tansiyondan büyük olmalı";return@setOnClickListener}
            if(r!=null) readings.removeAll{it.id==r.id}
            readings.add(Reading(r?.id ?: UUID.randomUUID().toString(),cal.timeInMillis,s,d,p))
            save();dialog.dismiss();render()
        }
    }
    inner class Plot(private val data:List<Reading>):View(this) {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c:Canvas) {
            super.onDraw(c)
            drawPlot(c,data,width,height,paint,::dp)
        }
    }
    private fun drawPlot(c:Canvas,data:List<Reading>,width:Int,height:Int,paint:Paint,metric:(Int)->Int) {
        paint.typeface=Typeface.DEFAULT
        if(data.isEmpty()){paint.color=Color.GRAY;paint.textSize=metric(14).toFloat();paint.textAlign=Paint.Align.CENTER;c.drawText("Grafik için ölçüm ekleyin",width/2f,height/2f,paint);return}
        val left=metric(75).toFloat();val top=metric(14).toFloat();val right=width-metric(34).toFloat();val bottom=height-metric(30).toFloat()
        if(right<=left || bottom<=top) return
        val all=data.flatMap{listOf(it.sys,it.dia,it.pulse)}
        val low=max(0, (all.minOrNull()!!/20)*20-20);val high=(all.maxOrNull()!!/20+1)*20
        fun y(v:Int)=bottom-(v-low).toFloat()/(high-low)*(bottom-top)
        val from=data.first().time; val to=data.last().time
        fun x(i:Int)=if(to==from)left else left+(right-left)*(data[i].time-from).toDouble().div(to-from).toFloat()
        paint.textSize=metric(10).toFloat();paint.strokeWidth=1f
        for(i in 0..4) {
            val n=low+(high-low)*i/4;val yy=y(n)
            paint.color=Color.LTGRAY;c.drawLine(left,yy,right,yy,paint)
            paint.color=ink;paint.textAlign=Paint.Align.LEFT;c.drawText(n.toString(),right+metric(4),yy+metric(3),paint)
        }
        val series=listOf(Triple("Büyük",data.map{it.sys},red),Triple("Küçük",data.map{it.dia},blue),Triple("Nabız",data.map{it.pulse},green))
        // Direct labels at each series' first point; resolve collisions while retaining a short colored leader.
        val order=series.indices.sortedBy { y(series[it].second.first()) }
        val labelY=FloatArray(series.size)
        val gap=metric(17).toFloat()
        order.forEachIndexed { rank,index ->
            val ideal=y(series[index].second.first()).coerceIn(top,bottom)
            labelY[index]=if(rank==0)ideal else max(ideal,labelY[order[rank-1]]+gap)
        }
        if(labelY[order.last()]>bottom){
            labelY[order.last()]=bottom
            for(rank in order.size-2 downTo 0) labelY[order[rank]]=min(labelY[order[rank]],labelY[order[rank+1]]-gap)
        }
        series.forEachIndexed { index,(name,points,color)->
            paint.color=color;paint.strokeWidth=metric(2).toFloat()
            points.forEachIndexed { i,v ->if(i>0)c.drawLine(x(i-1),y(points[i-1]),x(i),y(v),paint);c.drawCircle(x(i),y(v),metric(3).toFloat(),paint) }
            paint.typeface=Typeface.DEFAULT_BOLD;paint.textSize=metric(12).toFloat();paint.textAlign=Paint.Align.LEFT
            val ly=labelY[index]
            val textX=metric(3).toFloat()
            c.drawText(name,textX,ly-(paint.ascent()+paint.descent())/2f,paint)
            val leaderX=min(left-metric(7),textX+paint.measureText(name)+metric(5))
            c.drawLine(leaderX,ly,left-metric(5),ly,paint)
            c.drawLine(left-metric(5),ly,left,y(points.first()),paint)
        }
        paint.typeface=Typeface.DEFAULT;paint.color=ink;paint.textSize=metric(10).toFloat();paint.textAlign=Paint.Align.LEFT;c.drawText(shortFmt.format(Date(from)),left,height-metric(9).toFloat(),paint)
        if(to!=from){paint.textAlign=Paint.Align.RIGHT;c.drawText(shortFmt.format(Date(to)),right,height-metric(9).toFloat(),paint)}
    }
    private fun sharePdf() {
        val rows=filtered()
        if(rows.isEmpty()){
            Toast.makeText(this,"Paylaşılacak ölçüm yok.",Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val folder=File(cacheDir,"pdf_reports").apply { mkdirs() }
            val expiry=System.currentTimeMillis()-24L*60*60*1000
            folder.listFiles()?.filter { it.lastModified()<expiry }?.forEach { it.deleteRecursively() }
            val session=File(folder,UUID.randomUUID().toString()).apply { mkdirs() }
            val file=File(session,"Tansiyon-Takip.pdf")
            file.outputStream().use { pdf(it,rows) }
            val uri=FileProvider.getUriForFile(this,packageName+".files",file)
            fun shareIntent(target:String?=null)=Intent(Intent.ACTION_SEND).apply {
                type="application/pdf"
                putExtra(Intent.EXTRA_STREAM,uri)
                clipData=ClipData.newRawUri("Tansiyon-Takip.pdf",uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if(target!=null) setPackage(target)
            }
            // Opening WhatsApp lets the user select and confirm the recipient; no automatic send.
            try {
                startActivity(shareIntent("com.whatsapp"))
            } catch (_:ActivityNotFoundException) {
                try {
                    startActivity(shareIntent("com.whatsapp.w4b"))
                } catch (_:ActivityNotFoundException) {
                    Toast.makeText(this,"WhatsApp bulunamadı. Başka bir uygulama seçin.",Toast.LENGTH_LONG).show()
                    startActivity(Intent.createChooser(shareIntent(),"PDF paylaş"))
                }
            }
        }.onFailure {
            Toast.makeText(this,"PDF oluşturulamadı veya paylaşılamadı.",Toast.LENGTH_LONG).show()
        }
    }
    private fun pdf(out:OutputStream,data:List<Reading>) {
        val doc=PdfDocument()
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val left=36f; val right=559f
        val rowHeight=22f
        val gap=2*rowHeight
        val chartHeight=260f
        val contentBottom=775f
        var pageNumber=0
        fun text(c:Canvas,label:String,x:Float,y:Float,size:Float=12f,color:Int=ink,bold:Boolean=false,align:Paint.Align=Paint.Align.LEFT) {
            paint.style=Paint.Style.FILL;paint.color=color;paint.textSize=size
            paint.typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.textAlign=align;c.drawText(label,x,y,paint)
        }
        fun bar(c:Canvas,label:String,top:Float) {
            paint.style=Paint.Style.FILL;paint.color=Color.rgb(187,222,251)
            c.drawRect(left,top,right,top+30f,paint)
            text(c,label,(left+right)/2,top+20f,15f,ink,true,Paint.Align.CENTER)
        }
        fun newPage():PdfDocument.Page {
            val page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,++pageNumber).create())
            val c=page.canvas
            paint.style=Paint.Style.FILL;paint.color=Color.BLACK;c.drawRect(left,35f,right,75f,paint)
            text(c,"Tansiyon Takip",(left+right)/2,61f,21f,Color.WHITE,true,Paint.Align.CENTER)
            return page
        }
        fun finish(page:PdfDocument.Page) {
            val c=page.canvas
            text(c,"Muhammed Yusuf OLGUN",(left+right)/2,796f,10f,Color.DKGRAY,false,Paint.Align.CENTER)
            text(c,"Kişisel ölçüm kaydı; tıbbi teşhis değildir.",left,814f,9f,Color.DKGRAY)
            text(c,pageNumber.toString(),right,814f,9f,Color.DKGRAY,false,Paint.Align.RIGHT)
            doc.finishPage(page)
        }
        fun chart(c:Canvas,top:Float) {
            bar(c,"Ölçüm Grafiği",top)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=0.8f;paint.color=Color.BLACK
            c.drawRect(left,top,right,top+chartHeight,paint);paint.style=Paint.Style.FILL
            c.save()
            c.translate(left+6f,top+35f)
            drawPlot(c,data.sortedBy{it.time},(right-left-12f).toInt(),218,Paint(Paint.ANTI_ALIAS_FLAG)){it}
            c.restore()
        }
        val col=floatArrayOf(44f,278f,389f,504f)
        fun cells(c:Canvas,values:List<String>,baseline:Float,bold:Boolean=false,colors:List<Int> = List(4){ink}) {
            values.forEachIndexed { i,v ->
                text(c,v,col[i],baseline,11f,colors[i],bold,if(i==0) Paint.Align.LEFT else Paint.Align.CENTER)
            }
        }
        try {
            val chunks=data.chunked(27)
            chunks.forEachIndexed { index,rows ->
                val last=index==chunks.lastIndex
                val page=newPage()
                val c=page.canvas
                bar(c,"Ölçüm Tablosu",88f)
                paint.style=Paint.Style.FILL;paint.color=Color.rgb(219,234,254)
                c.drawRect(left,118f,right,145f,paint)
                cells(c,listOf("Tarih / Saat","Büyük (mmHg)","Küçük (mmHg)","Nabız (atım/dk)"),136f,true)
                var y=145f
                val colors=listOf(ink,red,blue,green)
                rows.forEachIndexed { i,r->
                    paint.color=if(i%2==0)pale else Color.WHITE
                    c.drawRect(left,y,right,y+rowHeight,paint)
                    cells(c,listOf(dateFmt.format(Date(r.time)),r.sys.toString(),r.dia.toString(),r.pulse.toString()),y+15f,false,colors)
                    y+=rowHeight
                }
                if(last){
                    fun average(values:List<Int>)=String.format(Locale("tr","TR"),"%.1f",values.average())
                    paint.color=Color.rgb(226,232,240);c.drawRect(left,y,right,y+rowHeight,paint)
                    cells(c,listOf("Ortalama",average(data.map{it.sys}),average(data.map{it.dia}),average(data.map{it.pulse})),y+15f,true,colors)
                    y+=rowHeight
                }
                paint.style=Paint.Style.STROKE;paint.strokeWidth=0.8f;paint.color=Color.BLACK
                c.drawRect(left,88f,right,y,paint);paint.style=Paint.Style.FILL
                if(last && y+gap+chartHeight<=contentBottom) {
                    chart(c,y+gap)
                    finish(page)
                } else {
                    finish(page)
                    if(last) {
                        val chartPage=newPage()
                        chart(chartPage.canvas,88f+gap)
                        finish(chartPage)
                    }
                }
            }
            doc.writeTo(out)
        } finally {doc.close()}
    }
}
