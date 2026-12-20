package com.olgun.tansiyon

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.pm.ActivityInfo
import android.animation.ObjectAnimator
import android.view.inputmethod.InputMethodManager
import android.content.Context
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.TextViewCompat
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
    private var fullGraph=false
    private var saving=false
    private var draft=listOf("","","")
    private var inputFields=listOf<EditText>()
    private lateinit var body: LinearLayout
    private val dateFmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr","TR"))
    private val shortFmt = SimpleDateFormat("dd.MM HH:mm", Locale("tr","TR"))
    private val prefs by lazy { getSharedPreferences("readings", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        period = savedInstanceState?.getInt("period") ?: 0
        fullGraph=savedInstanceState?.getBoolean("fullGraph") ?: false
        draft=savedInstanceState?.getStringArrayList("draft")?.toList() ?: listOf("","","")
        val array = runCatching { JSONArray(prefs.getString("data","[]")) }.getOrElse { JSONArray() }
        for (i in 0 until array.length()) runCatching {
            val r = array.getJSONObject(i)
            readings.add(Reading(r.getString("id"),r.getLong("time"),r.getInt("sys"),r.getInt("dia"),r.getInt("pulse")))
        }
        if(fullGraph) renderFullGraph() else render()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("period", period)
        outState.putBoolean("fullGraph",fullGraph)
        outState.putStringArrayList("draft",ArrayList(if(saving) listOf("","","") else if(inputFields.size==3) inputFields.map{it.text.toString()} else draft))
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
        val end=if(period==1) Calendar.getInstance().apply { timeInMillis=start;add(Calendar.DAY_OF_YEAR,1) }.timeInMillis else Long.MAX_VALUE
        return readings.filter { it.time>=start && it.time<end }.sortedByDescending { it.time }
    }
    private fun render() {
        WindowCompat.getInsetsController(window,window.decorView).show(WindowInsetsCompat.Type.systemBars())
        val root=column().apply { setBackgroundColor(Color.WHITE); setPadding(dp(12),dp(8),dp(12),dp(6)); isFocusableInTouchMode=true }
        root.setOnApplyWindowInsetsListener { v,i ->
            @Suppress("DEPRECATION")
            v.setPadding(dp(12)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(12)+i.systemWindowInsetRight,dp(6)+i.systemWindowInsetBottom)
            i
        }
        val header=txt("Tansiyon Takip",22f,Color.WHITE,true).apply { gravity=Gravity.CENTER; background=bg(Color.BLACK) }
        attachResetGesture(header)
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
        val fields=mutableListOf<EditText>()
        listOf(Triple("Büyük","mmHg",red),Triple("Küçük","mmHg",blue),Triple("Nabız","atım/dk",green)).forEachIndexed { index,(name,unit,color) ->
            val card=column().apply { background=bg(pale); setPadding(dp(4),dp(5),dp(4),dp(5)); gravity=Gravity.CENTER }
            card.addView(txt(name,13f).apply { gravity=Gravity.CENTER })
            val field=EditText(this).apply {
                inputType=android.text.InputType.TYPE_CLASS_NUMBER
                setSingleLine(true);gravity=Gravity.CENTER
                textSize=24f;setTextColor(color);setTypeface(null,Typeface.BOLD)
                setPadding(0,0,0,0);background=null
                hint="—";setHintTextColor(Color.LTGRAY)
                filters=arrayOf(android.text.InputFilter.LengthFilter(3))
                setText(draft.getOrElse(index){""});contentDescription=name
                imeOptions=if(index==2) android.view.inputmethod.EditorInfo.IME_ACTION_DONE else android.view.inputmethod.EditorInfo.IME_ACTION_NEXT
            }
            card.addView(field,LinearLayout.LayoutParams(-1,dp(46)))
            card.addView(txt(unit,11f).apply { gravity=Gravity.CENTER })
            fields.add(field);values.weight(card)
        }
        inputFields=fields
        for(i in 0..1) fields[i].setOnEditorActionListener { _,action,_ ->
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_NEXT){fields[i+1].requestFocus();true}else false
        }
        latestGroup.addBlock(values)
        val addButton=button("+ Ölçüm Ekle",true){}.apply { backgroundTintList=null; background=bg(red) }
        addButton.setOnClickListener { saveInline(addButton) }
        fields[2].setOnEditorActionListener { _,action,_ ->
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE){saveInline(addButton);true}else false
        }
        latestGroup.addBlock(addButton)
        val tableGroup=framedGroup()
        body.addBlock(tableGroup,margin=8)
        val choices=Spinner(this)
        choices.adapter=object:ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,listOf("Tümü","Bugün","Son 7 gün","Son 1 ay")) {
            override fun getView(position:Int,convertView:View?,parent:ViewGroup):View {
                return (super.getView(position,convertView,parent) as TextView).apply {
                    setSingleLine(true);textSize=12f;gravity=Gravity.END or Gravity.CENTER_VERTICAL
                    setPadding(0,0,0,0)
                }
            }
            override fun getDropDownView(position:Int,convertView:View?,parent:ViewGroup):View {
                return (super.getDropDownView(position,convertView,parent) as TextView).apply { setSingleLine(true) }
            }
        }.apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        choices.setSelection(period)
        choices.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent:AdapterView<*>?) {}
            override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) { if(period!=position){ rememberDraft(); period=position; render() } }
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
        val editHint=txt("Düzenlemek veya silmek için dokunun",12f,Color.DKGRAY).apply {
            gravity=Gravity.START or Gravity.CENTER_VERTICAL;setSingleLine(true)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this,8,12,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        tableFooter.addView(editHint,LinearLayout.LayoutParams(0,-1,1f).apply { marginEnd=dp(4) })
        choices.gravity=Gravity.END or Gravity.CENTER_VERTICAL
        tableFooter.addView(choices,LinearLayout.LayoutParams(dp(104),-1))
        tableGroup.setPadding(dp(7),dp(4),dp(7),dp(1))
        tableGroup.addBlock(tableFooter,36,0)
        val graphGroup=framedGroup()
        body.addBlock(graphGroup,margin=12)
        val graphBand=txt("Ölçüm Grafiği",16f,ink,true).apply { gravity=Gravity.CENTER; background=bg(Color.rgb(187,222,251),4) }
        graphGroup.addBlock(graphBand,38,0)
        graphGroup.addBlock(Plot(data.reversed(),false),210)
        graphBand.setOnTouchListener(GraphTapListener { openGraph() })
        root.addBlock(shareFooter(),margin=4)
    }
    @Suppress("ClickableViewAccessibility")
    private fun attachResetGesture(header:TextView) {
        var downX=0f
        var downY=0f
        var holding=false
        val reset=Runnable {
            if(holding && header.isAttachedToWindow && header.hasWindowFocus() && !isFinishing && !isDestroyed && !saving) {
                holding=false
                header.isPressed=false
                header.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                confirmReset(1)
            }
        }
        fun cancelHold() {
            holding=false
            header.isPressed=false
            header.removeCallbacks(reset)
        }
        header.isClickable=true
        header.setOnTouchListener { _,event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelHold()
                    if(!saving) {
                        downX=event.x;downY=event.y
                        holding=true;header.isPressed=true
                        header.postDelayed(reset,3000L)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val tolerance=dp(18)
                    if(abs(event.x-downX)>tolerance || abs(event.y-downY)>tolerance ||
                        event.x<0 || event.y<0 || event.x>=header.width || event.y>=header.height)cancelHold()
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN -> cancelHold()
            }
            true
        }
        header.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v:View) {}
            override fun onViewDetachedFromWindow(v:View) { cancelHold() }
        })
    }
    private fun confirmReset(step:Int) {
        if(isFinishing || isDestroyed || saving)return
        val message=when(step) {
            1 -> "Kayıtlı bütün ölçümler ("+readings.size+" kayıt) silinsin mi? Bu işlem tüm dönemleri kapsar."
            2 -> "Ölçüm geçmişi, ortalamalar ve grafikler sıfırlanacak. Devam etmek istiyor musunuz?"
            else -> "Son onay: Bütün kayıtlar kalıcı olarak silinecek ve geri getirilemeyecek."
        }
        AlertDialog.Builder(this)
            .setTitle("Tüm ölçümleri sil • "+step+"/3")
            .setMessage(message)
            .setNegativeButton("Vazgeç",null)
            .setPositiveButton(if(step<3)"Devam" else "Tümünü Sil"){_,_->
                if(step<3)confirmReset(step+1) else resetAll()
            }.show()
    }
    private fun resetAll() {
        if(saving)return
        // Persist the deletion before updating the UI, so old measurements cannot reappear on restart.
        if(!prefs.edit().remove("data").commit()) {
            Toast.makeText(this,"Kayıtlar silinemedi. Tekrar deneyin.",Toast.LENGTH_LONG).show()
            return
        }
        readings.clear()
        draft=listOf("","","")
        period=0
        fullGraph=false
        runCatching { File(cacheDir,"pdf_reports").deleteRecursively() }
        render()
        Toast.makeText(this,"Tüm ölçümler silindi.",Toast.LENGTH_SHORT).show()
    }
    private fun shareFooter():LinearLayout {
        val footer=column().apply { setBackgroundColor(Color.WHITE) }
        val shareRow=row().apply { gravity=Gravity.CENTER }
        val pdfButton=exportButton("PDF"){sharePdf()}.apply {
            minHeight=dp(44)
            minimumHeight=dp(44)
        }
        shareRow.addView(pdfButton,LinearLayout.LayoutParams(dp(160),dp(44)))
        footer.addBlock(shareRow,margin=0)
        val signature=txt("Muhammed Yusuf OLGUN",12f,Color.rgb(190,190,190)).apply { gravity=Gravity.CENTER }
        footer.addBlock(signature,24,0)
        return footer
    }
    private fun rememberDraft() {
        if(!saving && inputFields.size==3) draft=inputFields.map{it.text.toString()}
    }
    private fun saveInline(addButton:Button) {
        if(saving || inputFields.size!=3)return
        val f=inputFields
        val numbers=f.map{it.text.toString().toIntOrNull()}
        for(i in 0..2) {
            val n=numbers[i]
            if(n==null || n !in 1..999){f[i].error="1–999 arasında değer girin";f[i].requestFocus();return}
        }
        val sys=numbers[0]!!;val dia=numbers[1]!!;val pulse=numbers[2]!!
        if(sys<=dia){f[0].error="Büyük tansiyon küçük tansiyondan büyük olmalı";return}
        saving=true;draft=listOf("","","")
        readings.add(Reading(UUID.randomUUID().toString(),System.currentTimeMillis(),sys,dia,pulse))
        save()
        addButton.isEnabled=false
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(addButton.windowToken,0)
        f.forEach { v ->
            v.isEnabled=false
            ObjectAnimator.ofFloat(v,"alpha",1f,0.25f,1f,0.25f,1f).apply { duration=1000;start() }
        }
        addButton.postDelayed({
            saving=false;draft=listOf("","","")
            if(!isFinishing && !isDestroyed && !fullGraph) render()
        },1000)
    }
    private inner class GraphTapListener(private val action:()->Unit):View.OnTouchListener {
        private val detector=GestureDetector(this@MainActivity,object:GestureDetector.SimpleOnGestureListener(){
            override fun onDown(e:android.view.MotionEvent)=true
            override fun onDoubleTap(e:android.view.MotionEvent):Boolean { action();return true }
        })
        override fun onTouch(v:View,event:android.view.MotionEvent):Boolean {
            return detector.onTouchEvent(event)
        }
    }
    private fun openGraph() {
        if(saving || fullGraph)return
        rememberDraft();fullGraph=true
        requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        renderFullGraph()
    }
    private fun closeGraph() {
        fullGraph=false
        requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        render()
    }
    @Deprecated("Back compatibility")
    override fun onBackPressed() {
        if(fullGraph) closeGraph() else super.onBackPressed()
    }
    private fun renderFullGraph() {
        if(requestedOrientation!=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val root=column().apply { setBackgroundColor(Color.WHITE) }
        val dm=resources.displayMetrics
        val marginX=(dm.xdpi/5.08f).roundToInt().coerceIn(dp(12),dp(28))
        val marginY=(dm.ydpi/5.08f).roundToInt().coerceIn(dp(12),dp(28))
        root.setPadding(marginX,marginY,marginX,marginY)
        ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->
            val safe=insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(max(marginX,safe.left),max(marginY,safe.top),max(marginX,safe.right),max(marginY,safe.bottom));insets
        }
        val top=row()
        top.addView(txt("Ölçüm Grafiği",18f,ink,true),LinearLayout.LayoutParams(0,dp(36),1f))
        top.addView(button("Kapat"){closeGraph()},LinearLayout.LayoutParams(dp(84),dp(36)))
        root.addBlock(top,36,0)
        root.addView(Plot(filtered().reversed(),true),LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);ViewCompat.requestApplyInsets(root)
        WindowCompat.getInsetsController(window,window.decorView).apply {
            systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    private fun remove(r:Reading) {
        AlertDialog.Builder(this).setTitle("Ölçümü sil?").setMessage(dateFmt.format(Date(r.time))+" kaydı kalıcı olarak silinecek.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Sil"){_,_->rememberDraft();readings.removeAll{it.id==r.id}; save();render()}.show()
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
            save();rememberDraft();dialog.dismiss();render()
        }
    }
    inner class Plot(private val data:List<Reading>,private val expanded:Boolean):View(this) {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        init {
            contentDescription="Ölçüm Grafiği. Yatay görünümü açmak veya kapatmak için çift dokunun."
            setOnTouchListener(GraphTapListener { if(expanded) closeGraph() else openGraph() })
        }
        override fun onDraw(c:Canvas) {
            super.onDraw(c)
            drawPlot(c,data,width,height,paint,period==1,expanded,::dp)
        }
    }
    private fun drawPlot(c:Canvas,data:List<Reading>,width:Int,height:Int,paint:Paint,today:Boolean,showAverage:Boolean,metric:(Int)->Int) {
        paint.typeface=Typeface.DEFAULT
        paint.style=Paint.Style.FILL
        val left=metric(75).toFloat();val top=metric(14).toFloat();val right=width-metric(34).toFloat()
        val averageSpace=if(showAverage)metric(26) else 0
        val axisBottom=height-averageSpace
        val axisText=metric(10).toFloat()
        val bottom=axisBottom-metric(30).toFloat()
        if(right<=left || bottom<=top+metric(10))return
        val all=data.flatMap{listOf(it.sys,it.dia,it.pulse)}
        val low=if(all.isEmpty()) 0 else max(0,(all.minOrNull()!!/20)*20-20)
        val high=if(all.isEmpty()) 160 else (all.maxOrNull()!!/20+1)*20
        fun y(v:Int)=bottom-(v-low).toFloat()/(high-low)*(bottom-top)
        val from=data.firstOrNull()?.time ?:0L;val to=data.lastOrNull()?.time ?:0L
        fun xTime(time:Long):Float=if(to==from)(left+right)/2f else left+(right-left)*(time-from).toDouble().div(to-from).toFloat()
        fun x(i:Int)=xTime(data[i].time)
        paint.textSize=axisText;paint.strokeWidth=1f
        for(i in 0..4){
            val n=low+(high-low)*i/4;val yy=y(n)
            paint.color=Color.LTGRAY;c.drawLine(left,yy,right,yy,paint)
            paint.color=ink;paint.textAlign=Paint.Align.LEFT;c.drawText(n.toString(),right+metric(4),yy+metric(3),paint)
        }
        if(data.isNotEmpty()){
            // Use the actual recorded interval in every period, not a fixed 24-hour domain.
            val duration=to-from
            val pattern=when {
                today && duration<60_000L && duration>0L -> "HH:mm:ss"
                today -> "HH:mm"
                duration<60_000L && duration>0L -> "dd.MM HH:mm:ss"
                else -> "dd.MM HH:mm"
            }
            val fmt=SimpleDateFormat(pattern,Locale("tr","TR"))
            paint.textSize=axisText;paint.typeface=Typeface.DEFAULT
            val firstLabel=fmt.format(Date(from));val lastLabel=fmt.format(Date(to))
            val maxLabelWidth=max(paint.measureText(firstLabel),paint.measureText(lastLabel))
            val available=right-left
            // Limit ticks to the space available; endpoints always have separate aligned positions.
            val fitCount=(available/(maxLabelWidth+metric(10))).toInt().coerceIn(1,5)
            val maxDistinctIntervals=if(duration<60_000L) (duration/1000L).coerceAtLeast(1L) else (duration/60_000L).coerceAtLeast(1L)
            val intervals=min(fitCount.toLong(),maxDistinctIntervals).toInt().coerceAtLeast(1)
            if(to==from){
                paint.color=ink;paint.textAlign=Paint.Align.CENTER
                c.drawText(firstLabel,xTime(from),axisBottom-metric(9).toFloat(),paint)
            }else{
                val horizontalRoom=available
                if(2*maxLabelWidth+metric(6)>horizontalRoom)paint.textSize=(axisText*horizontalRoom/(2*maxLabelWidth+metric(6))).coerceAtLeast(metric(7).toFloat())
                val ticks=if(fitCount<3)1 else (intervals-1).coerceAtLeast(1)
                for(i in 0..ticks){
                    val t=from+((to-from).toDouble()*i/ticks).roundToLong()
                    val xx=xTime(t)
                    paint.color=Color.rgb(228,232,237);paint.strokeWidth=1f;c.drawLine(xx,top,xx,bottom,paint)
                    paint.color=ink;c.drawLine(xx,bottom,xx,bottom+metric(3),paint)
                    paint.textAlign=when(i){0->Paint.Align.LEFT;ticks->Paint.Align.RIGHT;else->Paint.Align.CENTER}
                    c.drawText(fmt.format(Date(t)),xx,axisBottom-metric(9).toFloat(),paint)
                }
            }
        }
        if(data.isEmpty()){
            paint.color=Color.GRAY;paint.textSize=metric(12).toFloat();paint.textAlign=Paint.Align.CENTER
            c.drawText("Grafik için ölçüm ekleyin",(left+right)/2,(top+bottom)/2,paint);return
        }
        val series=listOf(Triple("Büyük",data.map{it.sys},red),Triple("Küçük",data.map{it.dia},blue),Triple("Nabız",data.map{it.pulse},green))
        val order=series.indices.sortedBy{y(series[it].second.first())}
        val labelY=FloatArray(series.size)
        val gap=metric(17).toFloat()
        order.forEachIndexed { rank,index ->
            val ideal=y(series[index].second.first()).coerceIn(top,bottom)
            labelY[index]=if(rank==0)ideal else max(ideal,labelY[order[rank-1]]+gap)
        }
        if(labelY[order.last()]>bottom){
            labelY[order.last()]=bottom
            for(rank in order.size-2 downTo 0)labelY[order[rank]]=min(labelY[order[rank]],labelY[order[rank+1]]-gap)
        }
        series.forEachIndexed { index,(name,points,color)->
            paint.color=color;paint.strokeWidth=metric(2).toFloat()
            points.forEachIndexed { i,v->if(i>0)c.drawLine(x(i-1),y(points[i-1]),x(i),y(v),paint);c.drawCircle(x(i),y(v),metric(3).toFloat(),paint) }
            paint.typeface=Typeface.DEFAULT_BOLD;paint.textSize=metric(12).toFloat();paint.textAlign=Paint.Align.LEFT
            val ly=labelY[index];val textX=metric(3).toFloat()
            c.drawText(name,textX,ly-(paint.ascent()+paint.descent())/2f,paint)
            val leaderX=min(left-metric(7),textX+paint.measureText(name)+metric(5))
            c.drawLine(leaderX,ly,left-metric(5),ly,paint)
            c.drawLine(left-metric(5),ly,left,y(points.first()),paint)
        }
        if(showAverage) {
            paint.style=Paint.Style.FILL;paint.color=Color.rgb(226,232,240)
            c.drawRect(0f,axisBottom.toFloat(),width.toFloat(),height.toFloat(),paint)
            paint.typeface=Typeface.DEFAULT_BOLD;paint.textSize=metric(11).toFloat();paint.textAlign=Paint.Align.CENTER
            val values=listOf("Ortalama")+series.map{(name,points,_)->name+" "+String.format(Locale("tr","TR"),"%.1f",points.average())}
            val colors=listOf(ink,red,blue,green)
            values.forEachIndexed { i,v->paint.color=colors[i];c.drawText(v,width*(i+0.5f)/4f,axisBottom+averageSpace/2f-(paint.ascent()+paint.descent())/2f,paint) }
        }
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
            val fileName=dateFmt.format(Date())+" Tansiyon Takip.pdf"
            val file=File(session,fileName)
            file.outputStream().use { pdf(it,rows) }
            val uri=FileProvider.getUriForFile(this,packageName+".files",file)
            fun shareIntent(target:String?=null)=Intent(Intent.ACTION_SEND).apply {
                type="application/pdf"
                putExtra(Intent.EXTRA_STREAM,uri)
                clipData=ClipData.newRawUri(fileName,uri)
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
            text(c,pageNumber.toString(),right,814f,9f,Color.DKGRAY,false,Paint.Align.RIGHT)
            doc.finishPage(page)
        }
        fun chart(c:Canvas,top:Float) {
            bar(c,"Ölçüm Grafiği",top)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=0.8f;paint.color=Color.BLACK
            c.drawRect(left,top,right,top+chartHeight,paint);paint.style=Paint.Style.FILL
            c.save()
            c.translate(left+6f,top+35f)
            drawPlot(c,data.sortedBy{it.time},(right-left-12f).toInt(),218,Paint(Paint.ANTI_ALIAS_FLAG),period==1,true){it}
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
