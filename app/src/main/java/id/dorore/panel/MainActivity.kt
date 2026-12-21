package id.dorore.panel

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import java.net.NetworkInterface
import java.util.Locale

class MainActivity:Activity() {
    private lateinit var base:LinearLayout
    private lateinit var body:LinearLayout
    private var page=0
    private var dark=true
    private var bg=Color.BLACK
    private var fg=Color.WHITE
    private var muted=Color.GRAY
    private var surface=Color.DKGRAY
    private var line=Color.DKGRAY
    private var terminal:TerminalView?=null
    private var selected:TerminalSession?=null
    private var animator:ObjectAnimator?=null
    private var status:TextView?=null
    private var pending:Triple<String,Int,Int>?=null
    private val refresh=Handler(Looper.getMainLooper())
    private val poll=object:Runnable { override fun run() { if(page==0 && !Runtime.installing) render(); refresh.postDelayed(this,12000) } }
    private val prefs get()=getSharedPreferences("dorore",MODE_PRIVATE)
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        page=state?.getInt("page") ?: 0
        render()
    }
    override fun onSaveInstanceState(out:Bundle) { out.putInt("page",page); super.onSaveInstanceState(out) }
    override fun onStart() {
        super.onStart()
        Runtime.observer={ if(Runtime.installing && status!=null) status?.text=Runtime.progress else if(page!=2) render() }
        Runtime.outputObserver={ if(terminal?.currentSession==it) terminal?.onScreenUpdated() }
        render(); refresh.postDelayed(poll,12000)
    }
    override fun onStop() {
        super.onStop(); refresh.removeCallbacks(poll); animator?.cancel()
        Runtime.observer=null; Runtime.outputObserver=null
    }
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun colors(){
        dark=when(prefs.getString("theme","System")){"Dark"->true;"Light"->false;else->resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES}
        bg=if(dark) Color.BLACK else Color.WHITE; fg=if(dark) Color.WHITE else Color.BLACK
        muted=Color.parseColor(if(dark)"#A3A3A3" else "#666666")
        surface=Color.parseColor(if(dark)"#101010" else "#F7F7F7")
        line=Color.parseColor(if(dark)"#292929" else "#DDDDDD")
        window.statusBarColor=bg; window.navigationBarColor=bg
        window.decorView.systemUiVisibility=if(dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }
    private fun shape(fill:Int=surface,stroke:Int=line,radius:Int=12)=GradientDrawable().apply{setColor(fill);setCornerRadius(dp(radius).toFloat());setStroke(dp(1),stroke)}
    private fun column()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
    private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun text(value:String,size:Int=15,color:Int=fg,bold:Boolean=false)=TextView(this).apply{text=value;textSize=size.toFloat();setTextColor(color);if(bold)setTypeface(null,Typeface.BOLD);setPadding(0,dp(4),0,dp(4))}
    private fun space(parent:LinearLayout,h:Int){parent.addView(View(this),LinearLayout.LayoutParams(1,dp(h)))}
    private fun button(value:String,primary:Boolean=false,action:()->Unit)=TextView(this).apply{
        text=value;textSize=14f;setTextColor(if(primary)bg else fg);gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD)
        background=shape(if(primary)fg else surface,if(primary)fg else line,10);setPadding(dp(12),dp(12),dp(12),dp(12))
        minimumHeight=dp(48);isClickable=true;isFocusable=true;setOnClickListener{action()}
    }
    private fun addButton(parent:LinearLayout,value:String,primary:Boolean=false,action:()->Unit){
        parent.addView(button(value,primary,action),LinearLayout.LayoutParams(-1,-2));space(parent,8)
    }
    private fun heading(value:String,sub:String){body.addView(text(value,29,fg,true));body.addView(text(sub,14,muted));space(body,16)}
    private fun whale(size:Int=64):ImageView=ImageView(this).apply{
        setImageResource(R.drawable.whale)
        if(!dark) setColorFilter(Color.BLACK)
        layoutParams=LinearLayout.LayoutParams(dp(size),dp(size))
        contentDescription="Dorore whale"
    }
    private fun render(){
        animator?.cancel();terminal=null;status=null;colors()
        base=column().apply{setBackgroundColor(bg)}
        val header=row().apply{setPadding(dp(18),dp(12),dp(18),dp(10))}
        header.addView(whale(42));header.addView(text("  Dorore Panel",19,fg,true),LinearLayout.LayoutParams(0,-2,1f))
        header.addView(text(Instances.abi(),11,muted))
        base.addView(header)
        if(page==2){
            body=column().apply{setPadding(dp(12),dp(4),dp(12),dp(4))}
            base.addView(body,LinearLayout.LayoutParams(-1,0,1f));terminalPage()
        }else{
            val scroll=ScrollView(this).apply{isFillViewport=true}
            body=column().apply{setPadding(dp(20),dp(8),dp(20),dp(18))}
            scroll.addView(body);base.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
            when(page){0->overview();1->instancePage();3->network();4->settings()}
        }
        val nav=row().apply{setPadding(dp(4),dp(7),dp(4),dp(7));background=shape(surface,line,0)}
        listOf("Overview","Instances","Terminal","Network","Settings").forEachIndexed { index,label ->
            val tab=TextView(this).apply{
                text=label;textSize=11f;gravity=Gravity.CENTER;minHeight=dp(48);setTextColor(if(index==page)fg else muted)
                if(index==page){setTypeface(null,Typeface.BOLD);background=shape(bg,line,8)}
                setOnClickListener{page=index;render()}
            }
            nav.addView(tab,LinearLayout.LayoutParams(0,-2,1f))
        }
        base.addView(nav);setContentView(base)
    }
    private fun metric(name:String,value:String){
        val r=row().apply{background=shape();setPadding(dp(13),dp(10),dp(13),dp(10))}
        r.addView(text(name,13,muted),LinearLayout.LayoutParams(0,-2,1f));r.addView(text(value,15,fg,true));body.addView(r);space(body,7)
    }
    private fun overview(){
        heading("Overview","Your phone. Your server.")
        val list=Instances.list(this)
        val info=ActivityManager.MemoryInfo().also{getSystemService(ActivityManager::class.java).getMemoryInfo(it)}
        val battery=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level=battery?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1) ?: -1
        val scale=battery?.getIntExtra(BatteryManager.EXTRA_SCALE,100) ?: 100
        val temp=battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1) ?: -1
        metric("Device",Build.MODEL)
        metric("Android / CPU","${Build.VERSION.RELEASE} · ${java.lang.Runtime.getRuntime().availableProcessors()} cores")
        metric("Available RAM","${info.availMem/1048576} / ${info.totalMem/1048576} MB")
        metric("Free storage","%.1f GB".format(Locale.US,filesDir.usableSpace/1073741824.0))
        metric("Battery",if(level>=0 && scale>0)"${level*100/scale}%" else "Unavailable")
        metric("Battery temperature",if(temp>=0)"%.1f °C".format(temp/10.0) else "Unavailable")
        metric("Device uptime","${SystemClock.elapsedRealtime()/3600000}h ${SystemClock.elapsedRealtime()/60000%60}m")
        metric("Active sessions","${Runtime.allActive()}")
        space(body,12)
        if(Runtime.installing) installStatus() else if(list.isEmpty()){
            body.addView(whale(54));body.addView(text("No Linux instances",21,fg,true));body.addView(text("Choose a Linux root filesystem when you are ready. No distribution is bundled.",14,muted));space(body,12)
            addButton(body,"Create instance",true){wizard()}
        }else addButton(body,"Manage ${list.size} instance(s)",true){page=1;render()}
    }
    private fun installStatus(){
        val w=whale(54);body.addView(w)
        if(ValueAnimator.areAnimatorsEnabled()){
            animator=ObjectAnimator.ofFloat(w,View.TRANSLATION_Y,0f,-dp(7).toFloat(),0f).apply{duration=900;repeatCount=ValueAnimator.INFINITE;start()}
        }
        body.addView(text("Installing Linux",20,fg,true))
        status=text(Runtime.progress,14,muted);body.addView(status)
        addButton(body,"Cancel install"){Runtime.cancel.set(true);status?.text="Cancelling…"}
    }
    private fun instancePage(){
        heading("Instances","Manage independent Linux root filesystems.")
        if(Runtime.installing) installStatus()
        else {
            if(Runtime.error.isNotEmpty()){body.addView(text(Runtime.error,14,Color.parseColor("#E07070")));space(body,8)}
            addButton(body,"+ Create instance",true){wizard()}
        }
        val items=Instances.list(this)
        if(items.isEmpty()&&!Runtime.installing){space(body,16);body.addView(text("Nothing installed yet.",15,muted))}
        for(i in items){
            val c=column().apply{background=shape();setPadding(dp(14),dp(12),dp(14),dp(12))}
            c.addView(text(i.name,20,fg,true));c.addView(text("${i.distro} · ${Instances.abi()} · ${if(Runtime.active(i))"Running" else "Stopped"}",13,muted))
            c.addView(text("RAM target ${i.ram} MB  ·  Install budget ${i.storage} GB",12,muted));space(c,8)
            val actions=row();actions.addView(button(if(Runtime.active(i))"Terminal" else "Start",true){open(i)},LinearLayout.LayoutParams(0,-2,1f))
            actions.addView(button("Stop"){Runtime.stop(this,i)},LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(6)})
            actions.addView(button("More"){manage(i)},LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(6)})
            c.addView(actions);body.addView(c);space(body,10)
        }
    }
    private fun wizard(){
        val opts=column().apply{setPadding(dp(22),dp(12),dp(22),0)}
        val name=EditText(this).apply{hint="Instance name";setSingleLine();setText("alpine-server")};opts.addView(name)
        val info=ActivityManager.MemoryInfo().also{getSystemService(ActivityManager::class.java).getMemoryInfo(it)}
        val maxRam=(info.totalMem/1048576*3/4).toInt().coerceAtLeast(128)
        val ramLabel=TextView(this);opts.addView(ramLabel)
        val ram=SeekBar(this).apply{max=(maxRam-128).coerceAtLeast(0);progress=(512-128).coerceIn(0,max)}
        fun updateRam(){ramLabel.text="RAM target: ${ram.progress+128} MB (not a hard limit)"}
        updateRam();opts.addView(ram);ram.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean){updateRam()}
            override fun onStartTrackingTouch(s:SeekBar){}
            override fun onStopTrackingTouch(s:SeekBar){}
        })
        val budget=EditText(this).apply{hint="Storage budget (GB)";inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText("2")};opts.addView(budget)
        opts.addView(TextView(this).apply{text="Alpine 3.22.0 · ${Instances.alpineArch()}\nDownloaded only after confirmation. Custom files: tar, tar.gz, tar.xz. PRoot is not a security sandbox."})
        val d=AlertDialog.Builder(this).setTitle("Create instance").setView(opts).setNegativeButton("Cancel",null).setNeutralButton("Import file",null).setPositiveButton("Download Alpine",null).create()
        d.setOnShowListener {
            fun validated():Triple<String,Int,Int>?{
                val n=name.text.toString().trim();val g=budget.text.toString().toIntOrNull()
                if(n.isEmpty()||n.length>60){name.error="Enter 1–60 characters";return null}
                if(g==null||g !in 1..256||g.toLong()*1073741824>filesDir.usableSpace){budget.error="Budget must fit free storage";return null}
                return Triple(n,ram.progress+128,g)
            }
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val config=validated()?:return@setOnClickListener
                d.dismiss()
                AlertDialog.Builder(this).setTitle("Download official rootfs?").setMessage(Instances.alpineUrl()+"\n\nSHA-256 will be checked before extraction.").setNegativeButton("Cancel",null).setPositiveButton("Install"){_,_->startInstall(config,"Alpine 3.22.0",null)}.show()
            }
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{
                val config=validated()?:return@setOnClickListener
                pending=config;d.dismiss()
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),44)
            }
        };d.show()
    }
    override fun onActivityResult(request:Int,result:Int,data:Intent?){
        super.onActivityResult(request,result,data)
        if(request==44&&result==RESULT_OK){
            val config=pending?:return;val uri=data?.data?:return
            AlertDialog.Builder(this).setTitle("Trust this rootfs?").setMessage("Only import a root filesystem from a trusted source matching ${Instances.abi()}. Linux processes can access app data; PRoot is not a security boundary.").setNegativeButton("Cancel",null).setPositiveButton("Import"){_,_->startInstall(config,"Custom rootfs",uri)}.show()
        }
    }
    private fun startInstall(config:Triple<String,Int,Int>,distro:String,uri:Uri?){
        Runtime.install(applicationContext,config.first,distro,config.second,config.third,uri);page=1;render()
    }
    private fun manage(i:Instance){
        AlertDialog.Builder(this).setTitle(i.name).setItems(arrayOf("New terminal session","Rename","Delete")){_,which->
            when(which){
                0->open(i,true)
                1->{val e=EditText(this).apply{setText(i.name)};AlertDialog.Builder(this).setTitle("Rename instance").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->val n=e.text.toString().trim();if(n.isNotEmpty()&&n.length<=60){Instances.save(this,i.copy(name=n));render()}}.show()}
                2->if(Runtime.active(i)) toast("Stop all sessions first") else AlertDialog.Builder(this).setTitle("Delete ${i.name}?").setMessage("This permanently deletes its Linux files.").setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->
                    Thread{runCatching{Instances.delete(this,i)}.onFailure{runOnUiThread{toast(it.message?:"Delete failed")}};runOnUiThread{Runtime.sessions.remove(i.id);if(selected?.mSessionName==i.name)selected=null;render()}}.start()
                }.show()
            }
        }.show()
    }
    private fun open(i:Instance,new:Boolean=false){
        try{
            selected=if(new)Runtime.create(this,i) else Runtime.sessions[i.id]?.lastOrNull{it.pid>0&&it.isRunning}?:Runtime.create(this,i)
            page=2;render()
        }catch(e:Exception){toast(e.message?:"Runtime unavailable")}
    }
    private fun terminalPage(){
        val sessions=Runtime.sessions.values.flatten()
        if(selected !in sessions) selected=sessions.lastOrNull()
        val bar=row()
        bar.addView(button("Sessions"){if(sessions.isEmpty())toast("Create an instance first") else AlertDialog.Builder(this).setTitle("Terminal sessions").setItems(sessions.map{(it.mSessionName?:"Shell")+" • "+if(it.pid>0&&it.isRunning)"running" else "exited"}.toTypedArray()){_,n->selected=sessions[n];render()}.show()},LinearLayout.LayoutParams(0,-2,1f))
        bar.addView(button("+ New"){val items=Instances.list(this);if(items.isEmpty())wizard() else AlertDialog.Builder(this).setTitle("Open shell").setItems(items.map{it.name}.toTypedArray()){_,n->open(items[n],true)}.show()},LinearLayout.LayoutParams(0,-2,1f))
        body.addView(bar);space(body,6)
        val s=selected
        if(s==null){body.addView(text("No terminal sessions",21,fg,true));body.addView(text("Start a Linux instance to open a real PTY.",14,muted));return}
        val tv=TerminalView(this,null);terminal=tv
        tv.setTextSize(dp(prefs.getInt("font_size",14)));tv.setTypeface(Typeface.MONOSPACE)
        tv.setBackgroundColor(Color.BLACK);tv.isFocusableInTouchMode=true
        var ctrl=false;var alt=false;var shift=false
        tv.setTerminalViewClient(object:TerminalViewClient{
            override fun onScale(scale:Float):Float=scale
            override fun onSingleTapUp(e:MotionEvent){tv.requestFocus();keyboard(tv)}
            override fun shouldBackButtonBeMappedToEscape()=false
            override fun shouldEnforceCharBasedInput()=true
            override fun shouldUseCtrlSpaceWorkaround()=false
            override fun isTerminalViewSelected()=true
            override fun copyModeChanged(copyMode:Boolean){}
            override fun onKeyDown(keyCode:Int,e:KeyEvent,session:TerminalSession)=false
            override fun onKeyUp(keyCode:Int,e:KeyEvent)=false
            override fun onLongPress(event:MotionEvent)=false
            override fun readControlKey():Boolean=ctrl.also{ctrl=false}
            override fun readAltKey():Boolean=alt.also{alt=false}
            override fun readShiftKey():Boolean=shift.also{shift=false}
            override fun readFnKey()=false
            override fun onCodePoint(codePoint:Int,ctrlDown:Boolean,session:TerminalSession)=false
            override fun onEmulatorSet(){}
            override fun logError(tag:String,message:String){android.util.Log.e(tag,message)}
            override fun logWarn(tag:String,message:String){android.util.Log.w(tag,message)}
            override fun logInfo(tag:String,message:String){}
            override fun logDebug(tag:String,message:String){}
            override fun logVerbose(tag:String,message:String){}
            override fun logStackTraceWithMessage(tag:String,message:String,e:Exception){android.util.Log.e(tag,message,e)}
            override fun logStackTrace(tag:String,e:Exception){android.util.Log.e(tag,"Terminal",e)}
        })
        body.addView(tv,LinearLayout.LayoutParams(-1,0,1f))
        tv.attachSession(s);tv.requestFocus()
        val strip=HorizontalScrollView(this)
        val keys=row()
        fun send(v:String){val bytes=v.toByteArray();s.write(bytes,0,bytes.size)}
        mapOf("ESC" to "\u001b","TAB" to "\t","↑" to "\u001b[A","↓" to "\u001b[B","←" to "\u001b[D","→" to "\u001b[C","HOME" to "\u001b[H","END" to "\u001b[F","PGUP" to "\u001b[5~","PGDN" to "\u001b[6~").forEach{(label,key)->keys.addView(button(label){send(key)})}
        keys.addView(button("CTRL"){ctrl=true});keys.addView(button("ALT"){alt=true});keys.addView(button("SHIFT"){shift=true})
        keys.addView(button("Paste"){val clip=(getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0);clip?.coerceToText(this)?.toString()?.let{send(it)}})
        keys.addView(button("Keyboard"){keyboard(tv)});keys.addView(button("Hide"){(getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(tv.windowToken,0)})
        strip.addView(keys);body.addView(strip)
    }
    private fun keyboard(tv:View){(getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(tv,InputMethodManager.SHOW_IMPLICIT)}
    private fun network(){
        heading("Network","Local connectivity")
        val addresses=runCatching{NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}.filter{!it.isLoopbackAddress&&it is java.net.Inet4Address}.mapNotNull{it.hostAddress}}.getOrDefault(emptyList())
        metric("Local IPv4",addresses.joinToString().ifEmpty{"Unavailable"})
        body.addView(text("Networking uses Android's existing connection. Start services from the Linux terminal; use unprivileged ports (1024+). SSH and tunnels are not automatically configured in this alpha.",14,muted))
        space(body,14);addButton(body,"Open terminal",true){page=2;render()}
    }
    private fun settings(){
        heading("Settings","Local preferences")
        metric("Theme",prefs.getString("theme","System")?:"System")
        addButton(body,"Change theme"){AlertDialog.Builder(this).setTitle("Appearance").setItems(arrayOf("System","Dark","Light")){_,n->prefs.edit().putString("theme",arrayOf("System","Dark","Light")[n]).apply();render()}.show()}
        addButton(body,"Terminal font size"){val sizes=arrayOf("12","14","16","18","20");AlertDialog.Builder(this).setTitle("Font size").setItems(sizes){_,n->prefs.edit().putInt("font_size",sizes[n].toInt()).apply();render()}.show()}
        addButton(body,"Battery settings"){runCatching{startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}.onFailure{toast("Settings unavailable")}}
        addButton(body,"Stop all sessions"){Runtime.stopAll(this);toast("Stopping Linux processes")}
        space(body,12);body.addView(text("Dorore Panel 0.1.0-alpha",18,fg,true))
        body.addView(text("PRoot does not isolate untrusted workloads. Android may stop background processes. RAM targets do not enforce limits; storage budget applies during installation only. The app uses legacy target SDK for Linux guest executable compatibility.",14,muted))
    }
    private fun toast(message:String)=Toast.makeText(this,message,Toast.LENGTH_LONG).show()
}
