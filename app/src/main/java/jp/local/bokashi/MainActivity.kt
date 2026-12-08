package jp.local.bokashi

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val paper = Color.rgb(247,244,237)
    private val ink = Color.rgb(36,49,47)
    private val muted = Color.rgb(82,96,90)
    private val rust = Color.rgb(162,65,34)
    private val work = Executors.newSingleThreadExecutor()
    private lateinit var column: LinearLayout
    private var canvas: MaskCanvas? = null
    private var subtitle: TextView? = null
    private var save: Button? = null
    private var remove: Button? = null
    private var uri: Uri? = null
    private var sample = false
    private var photo: Bitmap? = null
    private var lastOutput: Uri? = null
    private var boxes = listOf<Box>()
    private var kinds = emptyList<String>()
    private var wantFaces = true
    private var wantPeople = false
    private var selection = -1
    private var strength = 5
    private var busy = false
    private var status = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (state!=null) {
            uri=state.getString("uri")?.let(Uri::parse)
            sample=state.getBoolean("sample")
            boxes=state.getFloatArray("boxes").orEmptyList().chunked(4).map { Box(it[0],it[1],it[2],it[3]) }
            kinds=state.getStringArrayList("kinds") ?: boxes.map { "manual" }
            wantFaces=state.getBoolean("faces",true)
            wantPeople=state.getBoolean("people",false)
            strength=state.getInt("strength",5)
            lastOutput=state.getString("output")?.let(Uri::parse)
        }
        home()
        if(uri!=null || sample) load()
    }
    private fun FloatArray?.orEmptyList() = this?.asList() ?: emptyList()
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("uri",uri?.toString());out.putBoolean("sample",sample)
        out.putFloatArray("boxes",boxes.flatMap { listOf(it.left,it.top,it.right,it.bottom) }.toFloatArray())
        out.putStringArrayList("kinds",ArrayList(kinds))
        out.putBoolean("faces",wantFaces);out.putBoolean("people",wantPeople)
        out.putInt("strength",strength);out.putString("output",lastOutput?.toString())
    }
    private fun dp(x:Int)=(resources.displayMetrics.density*x).roundToInt()
    private fun backdrop(color:Int,radius:Int)=GradientDrawable().apply { setColor(color);cornerRadius=dp(radius).toFloat() }
    private fun text(value:String,size:Int,color:Int=ink,bold:Boolean=false)=TextView(this).apply {
        text=value;textSize=size.toFloat();setTextColor(color)
        if(bold) typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        includeFontPadding=false
    }
    private fun button(label:String,primary:Boolean=false,action:()->Unit)=Button(this).apply {
        text=label;textSize=15f;isAllCaps=false;minHeight=dp(48);minimumHeight=dp(48)
        setTextColor(if(primary) Color.WHITE else ink)
        background=backdrop(if(primary) rust else Color.rgb(228,231,220),14)
        setOnClickListener { action() }
    }
    private fun row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
    private fun add(view:View,height:Int=-2,top:Int=0) {
        column.addView(view,LinearLayout.LayoutParams(-1,if(height<0) height else dp(height)).apply { topMargin=dp(top) })
    }
    private fun base(title:String) {
        canvas?.dispose();canvas=null;save=null;remove=null;subtitle=null
        val scroll=ScrollView(this).apply { setBackgroundColor(paper);isFillViewport=true }
        scroll.setOnApplyWindowInsetsListener { v,insets ->
            @Suppress("DEPRECATION")
            if(android.os.Build.VERSION.SDK_INT>=35) v.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            insets
        }
        column=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(14),dp(20),dp(28)) }
        scroll.addView(column);setContentView(scroll)
        val bar=row()
        bar.addView(ImageView(this).apply { setImageResource(jp.local.bokashi.R.drawable.ic_app) },dp(29),dp(29))
        bar.addView(text("ぼかし手帖",19,ink,true).apply { setPadding(dp(10),0,0,0) },LinearLayout.LayoutParams(0,-2,1f))
        bar.addView(text(title,13,muted))
        add(bar,42)
    }
    private fun home() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        base("素材選択")
        add(text("写真にモザイクを",30,ink,true),top=26)
        add(text("隠したい場所を指で囲んで、新しい画像に保存。",15,muted),top=8)
        val artwork=ImageView(this).apply {
            setImageBitmap(Pictures.sample());scaleType=ImageView.ScaleType.CENTER_CROP
            background=backdrop(ink,18);clipToOutline=true
            contentDescription="サンプル画像のカメラ"
            setOnClickListener { if(!busy) openSample() }
        }
        add(artwork,208,22)
        add(button("写真を選ぶ",true) { pick() },52,22)
        add(button("サンプルで試す") { openSample() },50,10)
        subtitle=text(status.ifEmpty { "素材と編集内容は端末内で処理します。" },14,muted)
        add(subtitle!!,top=20)
    }
    private fun pick() {
        if(busy) return
        val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE);type="image/*";putExtra(Intent.EXTRA_LOCAL_ONLY,true)
        }
        startActivityForResult(i,10)
    }
    private fun openSample() {
        if(busy) return
        sample=true;uri=null;boxes=emptyList();kinds=emptyList();selection=-1;lastOutput=null;status="";load()
    }
    @Deprecated("Platform document picker")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=10 || resultCode!=RESULT_OK) return
        val next=data?.data ?: return
        runCatching { contentResolver.takePersistableUriPermission(next,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        uri=next;sample=false;boxes=emptyList();kinds=emptyList();selection=-1;lastOutput=null;status="";load()
    }
    private fun load() {
        busy=true;subtitle?.text="写真を読み込んでいます…"
        val input=uri
        work.execute {
            val result=runCatching { if(input==null) Pictures.sample() else Pictures.decode(this,input,true) }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                busy=false
                result.onSuccess { photo=it;editor() }.onFailure { clear();report(it) }
            }
        }
    }
    private fun editor() {
        if (sample) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        base("写真の編集")
        add(text("隠す場所を選ぶ",25,ink,true),top=14)
        add(text("ドラッグで枠を追加。枠内で移動、右下の点で大きさを調整。",14,muted),top=7)
        canvas=MaskCanvas(this).also { view ->
            view.contentDescription="モザイク範囲の編集";view.background=backdrop(ink,14);view.clipToOutline=true
            view.source=photo;view.strength=strength;view.boxes=boxes;view.selected=selection
            view.onEdit={ next,index ->
                kinds=next.mapIndexed { i,b -> if(boxes.getOrNull(i)==b) kinds.getOrElse(i) { "manual" } else "manual" }
                boxes=next;selection=index
                if(view.boxes!=next) view.boxes=next
                view.selected=index;status="";updateActions()
            }
        }
        add(canvas!!,250,12)
        val detection=row()
        fun option(label:String,initial:Boolean,onChange:(Boolean)->Unit)=CheckBox(this).apply {
            text=label;isChecked=initial;setTextColor(ink);minHeight=dp(48)
            setOnCheckedChangeListener { _,checked -> onChange(checked) }
        }
        detection.addView(option("顔",wantFaces){wantFaces=it})
        detection.addView(option("全身",wantPeople){wantPeople=it})
        detection.addView(button("自動検出") { autoDetect() },LinearLayout.LayoutParams(0,dp(48),1f))
        add(detection,top=8)
        val controls=row()
        val label=text("モザイクの強さ  $strength",15,ink,true)
        controls.addView(label,LinearLayout.LayoutParams(0,-2,1f))
        remove=button("枠を削除") {
            if(selection in boxes.indices) {
                kinds=kinds.filterIndexed { i,_->i!=selection }
                boxes=boxes.filterIndexed { i,_->i!=selection };selection=-1
                canvas?.boxes=boxes;canvas?.selected=-1;updateActions()
            }
        }
        controls.addView(remove,LinearLayout.LayoutParams(dp(92),dp(48)))
        add(controls,top=10)
        val slider=SeekBar(this).apply {
            min=1;max=10;progress=strength;contentDescription="モザイクの強さ"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(s:SeekBar) {}
                override fun onStopTrackingTouch(s:SeekBar) {}
                override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean) {
                    strength=p;label.text="モザイクの強さ  $p";canvas?.strength=p
                }
            })
        }
        add(slider,44)
        subtitle=text("",14,muted);add(subtitle!!,top=2)
        save=button("加工した写真を保存",true) { export() };add(save!!,50,12)
        lastOutput?.let { saved ->
            add(button("保存した結果を開く") {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(saved,"image/png").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                    .onFailure { report(it) }
            },48,8)
        }
        add(button("別の素材を選ぶ") { leave() },48,8)
        updateActions()
    }
    private fun autoDetect() {
        if(busy) return
        if(!wantFaces && !wantPeople) { status="顔か全身を選んでください。";updateActions();return }
        val frame=photo ?: return
        val f=wantFaces;val p=wantPeople
        busy=true;canvas?.editable=false;status="端末内で検出しています…";updateActions()
        work.execute {
            val result=runCatching { Detectors.get(this).detect(frame,f,p) }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                busy=false;canvas?.editable=true
                result.onSuccess { candidates ->
                    val manual=boxes.filterIndexed { i,_ -> kinds.getOrNull(i)=="manual" }
                    boxes=manual+candidates.map { it.box }
                    kinds=manual.map { "manual" }+candidates.map { it.kind }
                    selection=-1;canvas?.selected=-1;canvas?.boxes=boxes
                    val nf=candidates.count { it.kind=="face" }
                    val np=candidates.count { it.kind=="person" }
                    status="検出　顔 ${nf}件・全身 ${np}件。隠す場所を確認してください。"
                    updateActions()
                }.onFailure { status="検出に失敗しました。";updateActions();report(it) }
            }
        }
    }
    private fun updateActions() {
        save?.isEnabled=!busy && boxes.isNotEmpty()
        save?.alpha=if(save?.isEnabled==true) 1f else .48f
        remove?.isEnabled=selection in boxes.indices && !busy
        remove?.alpha=if(remove?.isEnabled==true) 1f else .48f
        subtitle?.text=status.ifEmpty { if(boxes.isEmpty()) "プレビューをタップするか、対象を囲んでください。" else "モザイク ${boxes.size}か所" }
    }
    private fun export() {
        if(busy || boxes.isEmpty()) return
        val input=uri;val areas=boxes.toList();val level=strength
        busy=true;status="書き出し中…";updateActions()
        work.execute {
            val result=runCatching {
                val src=if(input==null) Pictures.sample() else Pictures.decode(this,input,false)
                try {
                    val out=Pictures.render(src,areas,level)
                    try { Pictures.saveImage(this,out) } finally { out.recycle() }
                } finally { src.recycle() }
            }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                busy=false
                result.onSuccess { lastOutput=it;status="「Pictures/Bokashi」に保存しました。";editor() }
                    .onFailure { status="保存できませんでした。";updateActions();report(it) }
            }
        }
    }
    private fun report(error:Throwable) {
        AlertDialog.Builder(this).setTitle("処理できませんでした").setMessage(error.localizedMessage ?: "素材を確認して、もう一度お試しください。")
            .setPositiveButton("閉じる",null).show()
    }
    private fun clear() {
        uri?.let { runCatching { contentResolver.releasePersistableUriPermission(it,Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        uri=null;sample=false;boxes=emptyList();kinds=emptyList();selection=-1;photo=null;lastOutput=null;status="";home()
    }
    private fun leave() {
        if(busy) return
        if(boxes.isEmpty()) clear() else AlertDialog.Builder(this).setTitle("編集を閉じますか？")
            .setMessage("この素材の編集枠を消して、素材選択に戻ります。").setNegativeButton("編集に戻る",null)
            .setPositiveButton("閉じる") { _,_->clear() }.show()
    }
    @Deprecated("Platform back")
    override fun onBackPressed() { if(photo!=null) leave() else super.onBackPressed() }
    override fun onDestroy() { canvas?.dispose();work.shutdown();super.onDestroy() }
}
