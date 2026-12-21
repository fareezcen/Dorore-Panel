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
    private var pendingSource:Uri?=null
    private var pendingBackup:String?=null
    private val refresh=Handler(Looper.getMainLooper())
    private val poll=object:Runnable { override fun run() { if(page==0 && !Runtime.installing) render(); refresh.postDelayed(this,12000) } }
    private val prefs get()=getSharedPreferences("dorore",MODE_PRIVATE)
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        page=state?.getInt("page") ?: 0
        pendingBackup=state?.getString("backup_instance")
        render()
        state?.getString("import_source")?.let { source -> base.post { wizard(Uri.parse(source)) } }
    }
    override fun onSaveInstanceState(out:Bundle) { out.putInt("page",page); out.putString("backup_instance",pendingBackup); pendingSource?.let { out.putString("import_source",it.toString()) }; super.onSaveInstanceState(out) }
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
        setImageResource(R.drawable.brand_tile)
        layoutParams=LinearLayout.LayoutParams(dp(size),dp(size))
        contentDescription="Dorore whale"
    }
    private fun render(){
        animator?.cancel();terminal=null;status=null;colors()
        base=column().apply{setBackgroundColor(bg)}
        val header=row().apply{setPadding(dp(18),dp(12),dp(18),dp(10))}
        header.addView(whale(44));header.addView(text("Dorore Panel",20,fg,true),LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(10) })
        header.addView(text(Instances.abi(),11,muted).apply { background=shape(surface,line,20);setPadding(dp(9),dp(5),dp(9),dp(5)) })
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
        val nav=row().apply{setPadding(dp(6),dp(6),dp(6),dp(8));background=shape(surface,line,22)}
        val icons=intArrayOf(R.drawable.nav_overview,R.drawable.nav_instances,R.drawable.nav_terminal,R.drawable.nav_network,R.drawable.nav_settings)
        listOf("Overview","Instances","Terminal","Network","Settings").forEachIndexed { index,label ->
            val active=index==page
            val tab=column().apply {
                gravity=Gravity.CENTER;minimumHeight=dp(62);setPadding(0,dp(5),0,dp(5))
                contentDescription=label;isSelected=active;isFocusable=true;isClickable=true
                background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(if(dark)0x33FFFFFF else 0x23000000),null,shape(fg,fg,18))
                setOnClickListener { if(page!=index){page=index;render()} }
            }
            val capsule=android.widget.FrameLayout(this).apply {
                if(active) background=shape(fg,fg,18)
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(icons[index]);setColorFilter(if(active)bg else muted);importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },android.widget.FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER))
            }
            tab.addView(capsule,LinearLayout.LayoutParams(dp(50),dp(32)))
            tab.addView(text(label,11,if(active)fg else muted,active).apply{gravity=Gravity.CENTER;setPadding(0,dp(3),0,0)})
            nav.addView(tab,LinearLayout.LayoutParams(0,-2,1f))
        }
        base.addView(nav,LinearLayout.LayoutParams(-1,-2).apply{setMargins(dp(10),0,dp(10),dp(6))});setContentView(base)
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
        metric("Active terminals","${Runtime.allActive()}")
        metric("Server services","${ServerManager.activeCount()}")
        if(Build.VERSION.SDK_INT>=29)metric("Thermal status",when(getSystemService(PowerManager::class.java).currentThermalStatus){0->"Normal";1->"Light";2->"Moderate";3->"Severe";4->"Critical";5->"Emergency";6->"Shutdown";else->"Unknown"})
        if(Runtime.error.isNotEmpty())body.addView(text(Runtime.error,13,Color.parseColor("#E07070")))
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
        if(BackupManager.message.isNotBlank()){body.addView(text(BackupManager.message,13,muted));if(BackupManager.busy())addButton(body,"Cancel backup"){BackupManager.cancel.set(true)}}
        if(Runtime.installing) installStatus()
        else {
            if(Runtime.error.isNotEmpty()){body.addView(text(Runtime.error,14,Color.parseColor("#E07070")));space(body,8)}
            addButton(body,"+ Create instance",true){wizard()}
            addButton(body,"Import rootfs file"){pickRootfs()}
        }
        val items=Instances.list(this)
        if(items.isEmpty()&&!Runtime.installing){space(body,16);body.addView(text("Nothing installed yet.",15,muted))}
        for(i in items){
            val c=column().apply{background=shape();setPadding(dp(14),dp(12),dp(14),dp(12))}
            c.addView(text(i.name,20,fg,true));c.addView(text("${i.distro} · ${Instances.abi()} · ${if(Runtime.active(i))"Running" else "Stopped"}",13,muted))
            c.addView(text("RAM target ${i.ram} MB  ·  Install budget ${StorageBudget.label(i.storage)}",12,muted));space(c,8)
            c.addView(text("${ServerManager.activeFor(i.id)} managed services",12,muted))
            val actions=row();actions.addView(button(if(Runtime.active(i))"Terminal" else "Start",true){open(i)},LinearLayout.LayoutParams(0,-2,1f))
            actions.addView(button("Stop"){Runtime.stop(this,i)},LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(6)})
            actions.addView(button("More"){manage(i)},LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(6)})
            c.addView(actions);body.addView(c);space(body,10)
        }
    }
    private fun dialog():AlertDialog.Builder=AlertDialog.Builder(this,if(dark)android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert)
    private fun pickRootfs(){
        if(Runtime.installing){toast("Wait for the current installation");return}
        val open=Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try { startActivityForResult(open,44) }
        catch(e:ActivityNotFoundException){
            try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),44) }
            catch(_:ActivityNotFoundException){toast("No file manager found. Install or enable an Android file picker.")}
        } catch(e:Exception){toast("Cannot open file picker: ${e.message}")}
    }
    private fun sourceInfo(uri:Uri):Pair<String,Long?> {
        var name="Selected rootfs";var size:Long?=null
        runCatching{
            contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME,android.provider.OpenableColumns.SIZE),null,null,null)?.use{c->
                if(c.moveToFirst()){
                    val n=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    val z=c.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if(n>=0&&!c.isNull(n))name=c.getString(n)
                    if(z>=0&&!c.isNull(z))size=c.getLong(z).takeIf{it>=0}
                }
            }
        }
        return name to size
    }
    private fun releaseImport(uri:Uri){
        runCatching{contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
    }
    private fun wizard(uri:Uri?=null){
        if(Runtime.installing){toast("Wait for the current installation");return}
        pendingSource=uri
        val selectedFile=uri?.let{sourceInfo(it)}
        val opts=column().apply{setPadding(dp(22),dp(10),dp(22),dp(12))}
        val source=column().apply{background=shape(surface,line,14);setPadding(dp(12),dp(10),dp(12),dp(10))}
        val images=DistroCatalog.images(Instances.abi())
        val distro=Spinner(this)
        if(uri==null){
            distro.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,images.map{it.name})
            source.addView(distro)
            source.addView(text("Checksum-verified catalog · ${Instances.abi()}",12,muted))
        }else{
            source.addView(text(selectedFile!!.first,16,fg,true))
            source.addView(text("Local archive · "+(selectedFile.second?.let{"%.1f MiB".format(Locale.US,it/1048576.0)}?:"Size unavailable"),12,muted))
        }
        opts.addView(source);space(opts,10)
        opts.addView(text("Instance name",13,fg,true))
        val name=EditText(this).apply{
            hint="Instance name";setSingleLine();setText("linux-server")
            setTextColor(fg);setHintTextColor(muted);background=shape(surface,line,10);setPadding(dp(12),dp(9),dp(12),dp(9))
        };opts.addView(name)
        val info=ActivityManager.MemoryInfo().also{getSystemService(ActivityManager::class.java).getMemoryInfo(it)}
        val maxRam=(info.totalMem/1048576*3/4).toInt().coerceAtLeast(128)
        space(opts,10)
        val ramLabel=text("",13,fg,true);opts.addView(ramLabel)
        val ram=SeekBar(this).apply{max=(maxRam-128).coerceAtLeast(0);progress=(512-128).coerceIn(0,max);progressTintList=android.content.res.ColorStateList.valueOf(fg);thumbTintList=android.content.res.ColorStateList.valueOf(fg)}
        fun updateRam(){ramLabel.text="RAM target: ${ram.progress+128} MiB"}
        updateRam();opts.addView(ram);opts.addView(text("Advisory only — no RAM is preallocated.",12,muted))
        ram.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean){updateRam()}
            override fun onStartTrackingTouch(s:SeekBar){}
            override fun onStopTrackingTouch(s:SeekBar){}
        })
        space(opts,10);opts.addView(text("Storage budget",13,fg,true))
        val available=(filesDir.usableSpace/1048576).coerceAtLeast(0)
        val suggested=StorageBudget.suggest(available)
        val budget=EditText(this).apply{
            hint="512 MB or 1.5 GB";inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine();setText("$suggested MB");setTextColor(fg);setHintTextColor(muted);background=shape(surface,line,10);setPadding(dp(12),dp(9),dp(12),dp(9))
        };opts.addView(budget);space(opts,6)
        val presets=row()
        listOf("128 MB","512 MB","1 GB","2 GB").forEach{v->presets.addView(button(v){budget.setText(v);budget.error=null}.apply{textSize=12f;setPadding(dp(3),dp(10),dp(3),dp(10))},LinearLayout.LayoutParams(0,-2,1f).apply{marginEnd=dp(4)})}
        opts.addView(presets)
        if(uri==null)distro.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{
            override fun onNothingSelected(parent:AdapterView<*>?){}
            override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){
                val image=images[position];budget.setText("${image.suggestedMiB} MB")
            }
        }
        opts.addView(text("Available: ${StorageBudget.label(available.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())}. This is an extraction ceiling, not reserved disk space. Actual free space is checked during installation.",12,muted))
        if(uri!=null)opts.addView(text("Trusted matching-architecture rootfs only (tar, tar.gz, tar.xz). PRoot is not an isolation boundary.",12,muted))
        else opts.addView(text("The rootfs downloads only after confirmation.",12,muted))
        val scroll=ScrollView(this).apply{addView(opts);isFillViewport=false}
        val builder=dialog().setTitle(if(uri==null)"Create instance" else "Import Linux").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton(if(uri==null)"Download Linux" else "Import",null)
        if(uri==null)builder.setNeutralButton("Choose file",null)
        val d=builder.create()
        var installing=false
        d.setOnDismissListener{pendingSource=null;if(uri!=null&&!installing)releaseImport(uri)}
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val n=name.text.toString().trim()
                if(n.isEmpty()||n.length>60){name.error="Enter 1–60 characters";return@setOnClickListener}
                val mib=StorageBudget.parse(budget.text.toString())
                if(mib==null){budget.error="Enter 64 MB – 256 GB (e.g. 512 MB, 1.5 GB)";budget.requestFocus();return@setOnClickListener}
                if(filesDir.usableSpace<32L*1024*1024){budget.error="Free up at least 32 MB of device storage";return@setOnClickListener}
                if(selectedFile?.second?.let{it>mib.toLong()*1048576}==true){budget.error="Budget is smaller than the selected archive";return@setOnClickListener}
                val config=Triple(n,ram.progress+128,mib)
                val image=if(uri==null)images.getOrNull(distro.selectedItemPosition) else null
                val message=if(uri==null) (image?.url?:"Unavailable")+"\n\nThe pinned or upstream checksum will be verified." else "Import ${selectedFile!!.first}? Only continue if you trust the rootfs source. Linux processes share the application's access."
                dialog().setTitle(if(uri==null)"Download rootfs?" else "Trust this rootfs?").setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Install"){_,_->
                    installing=true;d.dismiss();startInstall(config,image?.name?:"Custom rootfs",uri)
                }.show()
            }
            if(uri==null)d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{d.dismiss();pickRootfs()}
        };d.show()
    }
    override fun onActivityResult(request:Int,result:Int,data:Intent?){
        super.onActivityResult(request,result,data)
        if(request==45){
            val id=pendingBackup;pendingBackup=null
            if(result==RESULT_OK&&id!=null&&data?.data!=null){
                val instance=Instances.list(this).firstOrNull{it.id==id}
                if(instance!=null)runCatching{BackupManager.start(applicationContext,instance,data.data!!)}.onFailure{toast(it.message?:"Backup failed")}
                page=1;render()
            }
            return
        }
        if(request!=44||result!=RESULT_OK)return
        val uri=data?.data
        if(uri==null){toast("No file selected");return}
        if(((data?.flags ?: 0) and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)!=0)
            runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
        page=1;render();wizard(uri)
    }
    private fun startInstall(config:Triple<String,Int,Int>,distro:String,uri:Uri?){
        Runtime.install(applicationContext,config.first,distro,config.second,config.third,uri);page=1;render()
    }
    private fun manage(i:Instance){
        AlertDialog.Builder(this).setTitle(i.name).setItems(arrayOf("New terminal session","Add background service","Setup SSH server","Export rootfs backup","Rename","Delete")){_,which->
            when(which){
                0->open(i,true)
                1->serviceEditor(i)
                2->sshEditor(i)
                3->exportBackup(i)
                4->{val e=EditText(this).apply{setText(i.name)};AlertDialog.Builder(this).setTitle("Rename instance").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->val n=e.text.toString().trim();if(n.isNotEmpty()&&n.length<=60){Instances.save(this,i.copy(name=n));render()}}.show()}
                5->if(Runtime.active(i)||BackupManager.isBusy(i.id)) toast("Stop all sessions, services and backups first") else AlertDialog.Builder(this).setTitle("Delete ${i.name}?").setMessage("This permanently deletes its Linux files.").setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->
                    Thread{runCatching{Instances.delete(this,i);ServerManager.deleteFor(this,i.id)}.onFailure{runOnUiThread{toast(it.message?:"Delete failed")}};runOnUiThread{Runtime.sessions.remove(i.id);if(selected?.mSessionName==i.name)selected=null;render()}}.start()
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
    private fun addresses():List<String> = runCatching{NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}.filter{!it.isLoopbackAddress&&it is java.net.Inet4Address}.mapNotNull{it.hostAddress}}.getOrDefault(emptyList())
    private fun chooseInstance(action:(Instance)->Unit){
        val items=Instances.list(this)
        if(items.isEmpty()){toast("Create a Linux instance first");return}
        dialog().setTitle("Select Linux instance").setItems(items.map{it.name}.toTypedArray()){_,n->action(items[n])}.show()
    }
    private fun editField(parent:LinearLayout,label:String,value:String="",hint:String="",lines:Int=1):EditText{
        parent.addView(text(label,13,fg,true))
        return EditText(this).apply{
            setText(value);this.hint=hint;setTextColor(fg);setHintTextColor(muted)
            if(lines==1)setSingleLine(true) else {minLines=lines;gravity=Gravity.TOP;inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE}
            background=shape(surface,line,10);setPadding(dp(10),dp(8),dp(10),dp(8))
            parent.addView(this);space(parent,9)
        }
    }
    private fun check(parent:LinearLayout,label:String,checked:Boolean=false)=CheckBox(this).apply{
        text=label;setTextColor(fg);isChecked=checked;buttonTintList=android.content.res.ColorStateList.valueOf(fg);parent.addView(this)
    }
    private fun serviceEditor(i:Instance,previous:ServiceConfig?=null){
        val content=column().apply{setPadding(dp(20),dp(8),dp(20),dp(10))}
        val title=editField(content,"Service name",previous?.name?:"Web server")
        val cmd=editField(content,"Linux command",previous?.command?:"python3 -m http.server 8080 --bind 127.0.0.1","e.g. python3 app.py",3)
        val dir=editField(content,"Guest working directory",previous?.directory?:"/root","/root")
        val port=editField(content,"Expected TCP port (optional)",previous?.port?.takeIf{it>0}?.toString()?:"8080","1024–65535 or blank")
        port.inputType=android.text.InputType.TYPE_CLASS_NUMBER
        val restart=check(content,"Restart after exit (max 3 retries)",previous?.restart?:false)
        val boot=check(content,"Start on reboot if enabled in Settings",previous?.boot?:false)
        val lan=check(content,"Expected LAN binding (command controls exposure)",previous?.lan?:false)
        content.addView(text("Use foreground commands. Install required packages in Terminal first. Only run trusted commands; PRoot shares app privileges.",12,muted))
        val scroll=ScrollView(this).apply{addView(content)}
        val d=dialog().setTitle(if(previous==null)"New background service" else "Edit service").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val n=title.text.toString().trim();val c=cmd.text.toString().trim();val w=dir.text.toString().trim()
            val p=if(port.text.toString().isBlank())0 else port.text.toString().toIntOrNull()?:-1
            if(n.isEmpty()||n.length>60){title.error="Enter a valid name";return@setOnClickListener}
            if(c.isEmpty()||c.length>16000){cmd.error="Enter a valid Linux command";return@setOnClickListener}
            if(!w.startsWith("/")){dir.error="Use an absolute guest path";return@setOnClickListener}
            if(p!=0&&!ServerManager.validPort(p)){port.error="Use port 1024–65535";return@setOnClickListener}
            val config=ServiceConfig(previous?.id?:java.util.UUID.randomUUID().toString(),i.id,n,c,w,restart.isChecked,boot.isChecked,p,lan.isChecked)
            runCatching{ServerManager.save(this,config)}.onSuccess{d.dismiss();page=3;render()}.onFailure{toast(it.message?:"Cannot save")}
        }};d.show()
    }
    private fun sshEditor(i:Instance){
        val content=column().apply{setPadding(dp(20),dp(8),dp(20),dp(10))}
        content.addView(text("SSH access",20,fg,true))
        content.addView(text("Generate a key on your client with ssh-keygen -t ed25519. Paste the public .pub key only. The guest installs Dropbear if missing and uses key-only authentication.",13,muted));space(content,8)
        val key=editField(content,"OpenSSH public key","","ssh-ed25519 AAAA…",3)
        val port=editField(content,"SSH port","2222");port.inputType=android.text.InputType.TYPE_CLASS_NUMBER
        val lan=check(content,"Allow access from the local network",false)
        val restart=check(content,"Restart after exit (up to 3 retries)",true)
        val boot=check(content,"Start after reboot",false)
        content.addView(text("Loopback only by default. LAN binding allows connections from reachable networks; existing guest root authorized keys remain valid. No password login, automatic tunnel or automatic Internet exposure.",12,muted))
        val d=dialog().setTitle(i.name).setView(ScrollView(this).apply{addView(content)}).setNegativeButton("Cancel",null).setPositiveButton("Save and start",null).create()
        d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val publicKey=ServerManager.publicKey(key.text.toString())
            val p=port.text.toString().toIntOrNull()
            if(publicKey==null){key.error="Paste one valid OpenSSH public key, not a private key";return@setOnClickListener}
            if(p==null||!ServerManager.validPort(p)){port.error="Use port 1024–65535";return@setOnClickListener}
            if(ServerManager.list(this).any{it.instance==i.id&&it.kind=="ssh"}){toast("Remove the existing SSH configuration first");return@setOnClickListener}
            val config=ServiceConfig(java.util.UUID.randomUUID().toString(),i.id,"SSH server",ServerManager.sshCommand(publicKey,p,lan.isChecked),"/root",restart.isChecked,boot.isChecked,p,lan.isChecked,"ssh")
            runCatching{ServerManager.save(this,config);ServerManager.start(applicationContext,config)}.onSuccess{d.dismiss();page=3;render()}.onFailure{toast(it.message?:"Unable to start SSH");d.dismiss();page=3;render()}
        }};d.show()
    }
    private fun copy(value:String){
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Dorore Panel",value));toast("Copied")
    }
    private fun showLogs(config:ServiceConfig){
        val log=ServerManager.job(config.id)?.logs().orEmpty().ifBlank{"No process output yet."}
        val view=text(log,12,fg).apply{typeface=Typeface.MONOSPACE;setTextIsSelectable(true);setPadding(dp(16),dp(8),dp(16),dp(8))}
        dialog().setTitle("${config.name} logs").setView(ScrollView(this).apply{addView(view)}).setNeutralButton("Copy"){_,_->copy(log)}.setPositiveButton("Close",null).show()
    }
    private fun exportBackup(i:Instance){
        if(Runtime.active(i)||BackupManager.busy()){toast("Stop the instance and all services before backup");return}
        val filename=i.name.replace(Regex("[^A-Za-z0-9._-]"),"-")+".tar.gz"
        pendingBackup=i.id
        try{startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/gzip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,filename).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION),45)}
        catch(e:Exception){pendingBackup=null;toast("Cannot open backup destination: ${e.message}")}
    }
    private fun network(){
        heading("Network & services","Manage independent background Linux processes.")
        val ips=addresses()
        metric("Local IPv4",ips.joinToString().ifEmpty{"Unavailable"})
        metric("Managed services","${ServerManager.activeCount()} running / starting")
        addButton(body,"+ Background service",true){chooseInstance{serviceEditor(it)}}
        addButton(body,"+ SSH server"){chooseInstance{sshEditor(it)}}
        val instances=Instances.list(this).associateBy{it.id}
        val configs=ServerManager.list(this).filter{instances.containsKey(it.instance)}
        if(configs.isEmpty())body.addView(text("No services configured.",15,muted))
        configs.forEach{config->
            val job=ServerManager.job(config.id)
            val c=column().apply{background=shape();setPadding(dp(14),dp(12),dp(14),dp(12))}
            c.addView(text(config.name,18,fg,true));c.addView(text("${instances[config.instance]?.name} · ${job?.state?:"Stopped"}",13,muted))
            if(job?.active==true)c.addView(text("Uptime: ${job.uptime()}",12,muted))
            if(config.port>0)c.addView(text("TCP ${config.port} · ${if(config.lan)"LAN" else "Local"} · configured",12,muted))
            c.addView(text("Restart: ${if(config.restart)"On" else "Off"} · Boot: ${if(config.boot)"On" else "Off"}",12,muted))
            val actions=row()
            actions.addView(button(if(job?.active==true)"Stop" else "Start",true){
                runCatching{if(job?.active==true)ServerManager.stop(applicationContext,config.id) else ServerManager.start(applicationContext,config)}.onFailure{toast(it.message?:"Service failed")};render()
            },LinearLayout.LayoutParams(0,-2,1f))
            actions.addView(button("Logs"){showLogs(config)},LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(5)})
            actions.addView(button("More"){
                val options=mutableListOf("Edit service","Delete service")
                if(config.port>0)options.add("Check TCP port")
                if(config.kind=="ssh")options.add("Copy SSH command")
                dialog().setTitle(config.name).setItems(options.toTypedArray()){_,n->
                    when(options[n]){
                        "Edit service"->if(job?.active==true)toast("Stop the service first") else if(config.kind=="ssh")toast("For SSH changes, delete the service and configure SSH again") else instances[config.instance]?.let{serviceEditor(it,config)}
                        "Delete service"->if(job?.active==true)toast("Stop the service first") else dialog().setTitle("Delete service configuration?").setMessage("Guest files will remain. Existing SSH public keys in the guest are not removed.").setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->runCatching{ServerManager.remove(this,config.id)}.onFailure{toast(it.message?:"Cannot delete")};render()}.show()
                        "Check TCP port"->Thread{val reachable=ServerManager.portReachable(config.port);runOnUiThread{toast(if(reachable)"TCP ${config.port} responds locally (ownership not verified)" else "TCP ${config.port} is not reachable locally")}}.start()
                        "Copy SSH command"->copy("ssh -p ${config.port} root@${if(config.lan)ips.firstOrNull()?:"127.0.0.1" else "127.0.0.1"}")
                    }
                }.show()
            },LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(5)})
            c.addView(actions);body.addView(c);space(body,10)
        }
        body.addView(text("A running process is not proof of an open port. Use Check TCP port or the service logs. Android shares the device network; public IP, router forwarding and CGNAT are outside Dorore's control.",13,muted))
    }
    private fun settings(){
        heading("Settings","Local preferences")
        metric("Theme",prefs.getString("theme","System")?:"System")
        addButton(body,"Change theme"){AlertDialog.Builder(this).setTitle("Appearance").setItems(arrayOf("System","Dark","Light")){_,n->prefs.edit().putString("theme",arrayOf("System","Dark","Light")[n]).apply();render()}.show()}
        addButton(body,"Terminal font size"){val sizes=arrayOf("12","14","16","18","20");AlertDialog.Builder(this).setTitle("Font size").setItems(sizes){_,n->prefs.edit().putInt("font_size",sizes[n].toInt()).apply();render()}.show()}
        val wake=check(body,"Keep CPU awake while server runs",prefs.getBoolean("keep_awake",false))
        wake.setOnCheckedChangeListener{_,v->prefs.edit().putBoolean("keep_awake",v).apply()}
        val guard=check(body,"Battery guard: stop on ≥45 °C or ≤5% unplugged",prefs.getBoolean("battery_guard",true))
        guard.setOnCheckedChangeListener{_,v->prefs.edit().putBoolean("battery_guard",v).apply()}
        val boot=check(body,"Allow marked services to start after reboot",prefs.getBoolean("boot_enabled",false))
        boot.setOnCheckedChangeListener{_,v->prefs.edit().putBoolean("boot_enabled",v).apply()}
        body.addView(text("Android or the manufacturer may stop background processes. Wake lock is optional and may increase power use; battery guard is best-effort.",12,muted))
        addButton(body,"Battery settings"){runCatching{startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}.onFailure{toast("Settings unavailable")}}
        addButton(body,"Stop all sessions"){Runtime.stopAll(this);toast("Stopping Linux processes")}
        space(body,12);body.addView(text("Dorore Panel 0.2.0-alpha",18,fg,true))
        body.addView(text("PRoot does not isolate untrusted workloads. Android may stop background processes. RAM targets do not enforce limits; storage budget applies during installation only. The app uses legacy target SDK for Linux guest executable compatibility.",14,muted))
    }
    private fun toast(message:String)=Toast.makeText(this,message,Toast.LENGTH_LONG).show()
}
