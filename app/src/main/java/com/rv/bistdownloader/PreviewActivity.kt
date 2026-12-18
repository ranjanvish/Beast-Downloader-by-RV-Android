package com.rv.bistdownloader

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.KeyEvent
import android.widget.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.doAfterTextChanged
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.ui.PlayerView
import org.json.JSONObject
import org.json.JSONArray
import java.util.concurrent.Executors

/** A single download decision screen with advanced choices folded away. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PreviewActivity:ComponentActivity(){
 private lateinit var id:String
 private lateinit var info:JSONObject
 private lateinit var options:JSONObject
 private lateinit var content:LinearLayout
 private lateinit var status:TextView
 private lateinit var playerView:PlayerView
 private lateinit var imageView:ImageView
 private lateinit var download:Button
 private lateinit var start:EditText
 private lateinit var end:EditText
 private lateinit var rangeView:ClipRangeView
 private lateinit var rangeFields:LinearLayout
 private lateinit var rangePanel:LinearLayout
 private lateinit var selectedLabel:TextView
 private lateinit var quality:Spinner
 private lateinit var audio:Spinner
 private lateinit var imageFormat:Spinner
 private lateinit var advanced:LinearLayout
 private lateinit var fullButton:Button
 private lateinit var clipButton:Button
 private val fields=linkedMapOf<String,View>()
 private val selectValues=mutableMapOf<String,List<String>>()
 private val mediaButtons=mutableMapOf<String,Button>()
 private val modeRows=mutableMapOf<String,View>()
 private var output="video"
 private var duration=0.0
 private var binding=false
 private var selectedPlayback=false
 private var selectedEnd=0L
 private var previewLimit=0
 private var playbackSpeed=1f
 private var repeatClip=false
 private var player:ExoPlayer?=null
 private var generation=0
 private val jobs=Executors.newSingleThreadExecutor()
 private val handler=Handler(Looper.getMainLooper())
 private val watch=object:Runnable{override fun run(){val p=player;if(p!=null&&selectedPlayback&&p.currentPosition>=selectedEnd){if(repeatClip){p.seekTo(Math.round(parse(start.text.toString())*1000));p.play()}else{p.pause();p.seekTo(selectedEnd);selectedPlayback=false}};handler.postDelayed(this,80)}}
 private val dark get()=intent.getStringExtra("theme")=="dark"
 private val ink get()=Color.parseColor(if(dark)"#E7EDF7" else "#14191F")
 private val bg get()=Color.parseColor(if(dark)"#10151D" else "#FAFBFE")
 private val surface get()=Color.parseColor(if(dark)"#1B2330" else "#FFFFFF")
 private val accent get()=Color.parseColor(if(dark)"#A8C7FA" else "#0062EF")
 private val wash get()=Color.parseColor(if(dark)"#263956" else "#EDF3FC")
 private val muted get()=Color.parseColor(if(dark)"#A9B6CA" else "#59677B")
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun shape(color:Int,stroke:Boolean=false)=GradientDrawable().apply{setColor(color);cornerRadius=dp(12).toFloat();if(stroke)setStroke(dp(1),if(dark)Color.parseColor("#344154")else Color.parseColor("#DCE2EA"))}
 private fun column()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
 private fun label(text:String,size:Float=14f)=TextView(this).apply{this.text=text;textSize=size;setTextColor(ink);setPadding(0,dp(8),0,dp(8))}
 private fun button(text:String,primary:Boolean=false,action:()->Unit)=Button(this).apply{this.text=text;isAllCaps=false;textSize=14f;stateListAnimator=null;elevation=0f;minHeight=dp(48);minimumHeight=dp(48);setPadding(dp(10),0,dp(10),0);background=shape(if(primary)accent else wash);setTextColor(if(primary&&!dark)Color.WHITE else if(primary)Color.parseColor("#112C52")else accent);setOnClickListener{attempt(action)}}
 private fun attempt(action:()->Unit){try{action()}catch(e:Exception){status.text=e.message?:"Please check your selection";Toast.makeText(this,e.message,Toast.LENGTH_LONG).show()}}
 private fun add(parent:LinearLayout,view:View,top:Int=8){parent.addView(view,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(top)})}
 private fun row(parent:LinearLayout,vararg views:View){val line=LinearLayout(this);views.forEachIndexed{i,v->line.addView(v,LinearLayout.LayoutParams(0,-2,1f).apply{if(i>0)leftMargin=dp(6)})};add(parent,line)}
 private fun select(parent:LinearLayout,title:String,key:String,values:List<Pair<String,String>>,value:String):Spinner {
  val wrap=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL;background=shape(surface,true);setPadding(dp(12),dp(3),dp(8),dp(3))};wrap.addView(label(title,13f).apply{setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(dp(94),-2))
  val spinner=Spinner(this).apply{minimumHeight=dp(48);contentDescription=title}
  spinner.adapter=object:ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,values.map{it.second}){
   override fun getView(position:Int,convertView:View?,parent:android.view.ViewGroup):View=super.getView(position,convertView,parent).also{(it as TextView).apply{setTextColor(ink);textSize=14f;maxLines=2}}
   override fun getDropDownView(position:Int,convertView:View?,parent:android.view.ViewGroup):View=super.getDropDownView(position,convertView,parent).also{(it as TextView).apply{setTextColor(ink);setBackgroundColor(surface);setPadding(dp(16),dp(14),dp(16),dp(14));textSize=14f}}
  }
  val ids=values.map{it.first};selectValues[key]=ids;fields[key]=spinner;modeRows[key]=wrap
  spinner.setSelection(ids.indexOf(value).coerceAtLeast(0));wrap.addView(spinner,LinearLayout.LayoutParams(0,-2,1f));add(parent,wrap);return spinner
 }
 private fun text(parent:LinearLayout,title:String,key:String,value:String):EditText {add(parent,label(title,12f));return EditText(this).apply{setText(value);hint=title;contentDescription=title;setSingleLine();textSize=14f;setTextColor(ink);setHintTextColor(muted);background=shape(surface,true);setPadding(dp(12),dp(10),dp(12),dp(10));minimumHeight=dp(48);fields[key]=this;add(parent,this)}}
 private fun check(parent:LinearLayout,title:String,key:String){add(parent,CheckBox(this).apply{text=title;textSize=14f;setTextColor(ink);minHeight=dp(48);isChecked=options.optBoolean(key);buttonTintList=android.content.res.ColorStateList.valueOf(accent);fields[key]=this})}
 override fun onCreate(state:Bundle?){super.onCreate(state)
  id=intent.getStringExtra("id")?:run{finish();return};val item=runCatching{Store.get(id)}.getOrElse{finish();return}
  info=item.optJSONObject("info")?:run{finish();return};options=JSONObject(item.getJSONObject("options").toString());output=options.optString("output","video");duration=info.optDouble("duration",0.0)
  state?.getString("draft")?.let{runCatching{options=JSONObject(it);output=options.getString("output")}}
  window.decorView.setOnApplyWindowInsetsListener{v,i->v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom);i.consumeSystemWindowInsets()}
  val shell=column().apply{setBackgroundColor(bg)};setContentView(shell);status=label("Preparing preview…",12f).apply{setTextColor(muted)}
  val heading=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(dp(12),dp(8),dp(16),dp(8))}
  heading.addView(button("‹"){leave()},LinearLayout.LayoutParams(dp(48),dp(48)))
  heading.addView(label("Choose your download",20f).apply{setTypeface(null,Typeface.BOLD);setPadding(dp(12),0,0,0)},LinearLayout.LayoutParams(0,-2,1f))
  heading.addView(ImageView(this).apply{setImageResource(R.drawable.rv_logo);contentDescription="RV logo"},LinearLayout.LayoutParams(dp(28),dp(28)));shell.addView(heading)
  val scroll=ScrollView(this).apply{isFillViewport=true};content=column().apply{setPadding(dp(16),0,dp(16),dp(20))};scroll.addView(content);shell.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  playerView=PlayerView(this).apply{setBackgroundColor(Color.BLACK);controllerShowTimeoutMs=3000;setShowNextButton(false);setShowPreviousButton(false);setShowRewindButton(true);setShowFastForwardButton(true);contentDescription="Video preview"};content.addView(playerView,LinearLayout.LayoutParams(-1,dp(200)))
  imageView=ImageView(this).apply{adjustViewBounds=true;scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="Image preview";visibility=View.GONE};content.addView(imageView,LinearLayout.LayoutParams(-1,dp(200)))
  add(content,label(item.getString("title"),18f).apply{setTypeface(null,Typeface.BOLD);maxLines=3},4)
  val modes=LinearLayout(this).apply{background=shape(wash);setPadding(dp(3),dp(3),dp(3),dp(3))}
  for(mode in listOf("video","audio","image")){val b=button(mode.replaceFirstChar{it.uppercase()}){switchOutput(mode)};mediaButtons[mode]=b;b.isEnabled=(!info.optBoolean("directImage")||mode=="image") && (!info.optBoolean("audioOnly")||mode!="video");modes.addView(b,LinearLayout.LayoutParams(0,dp(46),1f))};add(content,modes,2)
  val formats=info.optJSONArray("formats")?:JSONArray();val all=(0 until formats.length()).map{formats.getJSONObject(it)}
  quality=select(content,"Quality","videoFormat",listOf("" to "Best available · original")+all.filter{it.optString("vcodec","none")!="none"}.sortedByDescending{it.optInt("height")}.map{it.getString("format_id") to "${it.optInt("height")}p · ${it.optString("ext")} · ${it.optInt("fps")} fps"},options.optString("videoFormat"))
  audio=select(content,"Audio","audioTrack",listOf("" to "Original / best available")+all.filter{it.optString("acodec","none")!="none"}.map{it.getString("format_id") to "${it.optString("language","Source")} · ${it.optString("ext")} · ${it.optDouble("abr",0.0).toInt()} kbps"},options.optString("audioTrack"))
  imageFormat=select(content,"Image format","imageOutput",listOf("original","jpg","png","webp").map{it to if(it=="original")"Original source" else it.uppercase()},options.optString("imageOutput"))
  rangePanel=column().apply{background=shape(surface,true);setPadding(dp(12),0,dp(12),dp(12))};add(content,rangePanel);rangePanel.addView(label("Download range",16f).apply{setTypeface(null,Typeface.BOLD)})
  fullButton=button("Full video"){start.setText("0:00");end.setText("");showRange(false)};clipButton=button("Select clip"){showRange(true)};row(rangePanel,fullButton,clipButton)
  rangeFields=column();add(rangePanel,rangeFields,0);selectedLabel=label("",12f).apply{setTextColor(accent)};rangeFields.addView(selectedLabel)
  rangeView=ClipRangeView(this,accent,muted).apply{contentDescription="Clip start and end. You can also edit the time fields below."};rangeFields.addView(rangeView,LinearLayout.LayoutParams(-1,dp(48)))
  val timeRow=LinearLayout(this);val left=column();val right=column();timeRow.addView(left,LinearLayout.LayoutParams(0,-2,1f));timeRow.addView(right,LinearLayout.LayoutParams(0,-2,1f).apply{leftMargin=dp(10)});rangeFields.addView(timeRow)
  start=text(left,"Start time","start",formatTime(options.optDouble("start")));end=text(right,"End time","end",options.optDouble("end").let{if(it>0)formatTime(it)else ""});end.hint="Full length"
  rangeView.onChange={s,e,leftHandle->binding=true;start.setText(formatTime(s));end.setText(formatTime(e));binding=false;selectedPlayback=false;player?.pause();player?.seekTo(Math.round((if(leftHandle)s else e)*1000));updateRange()}
  start.doAfterTextChanged{if(!binding)updateRange()};end.doAfterTextChanged{if(!binding)updateRange()}
  row(rangeFields,button("Set start here"){start.setText(formatTime((player?.currentPosition?:0)/1000.0))},button("Set end here"){end.setText(formatTime((player?.currentPosition?:0)/1000.0))})
  row(rangeFields,button("− 1 frame"){stepFrame(-1)},button("+ 1 frame"){stepFrame(1)})
  add(rangeFields,CheckBox(this).apply{text="Loop this clip";setTextColor(ink);setOnCheckedChangeListener{_,checked->repeatClip=checked}})
  add(rangeFields,button("▶ Play selected clip"){save();selectedEnd=((parse(end.text.toString()).takeIf{it>0}?:duration)*1000).toLong();require(selectedEnd>0){"Choose an end time first"};player?.seekTo((parse(start.text.toString())*1000).toLong());scroll.smoothScrollTo(0,0);selectedPlayback=true;player?.play()})
  add(content,button("More options  ⌄"){advanced.visibility=if(advanced.visibility==View.GONE)View.VISIBLE else View.GONE});advanced=column().apply{visibility=View.GONE};add(content,advanced,0)
  add(advanced,label("Subtitles, filename and conversion",12f).apply{setTextColor(muted)})
  select(advanced,"Video container","container",listOf("auto","mp4","mkv","webm").map{it to if(it=="auto")"Original / automatic"else it.uppercase()},options.optString("container"))
  select(advanced,"Audio format","audioOutput",listOf("original","mp3","m4a","opus","wav","flac","ogg").map{it to if(it=="original")"Original source"else it.uppercase()},options.optString("audioOutput"))
  select(advanced,"Audio bitrate","bitrate",listOf("0" to "Best available")+listOf(64,80,96,112,128,160,192,224,256,320).map{it.toString() to "$it kbps"},options.optInt("bitrate").toString())
  val thumbs=info.optJSONArray("thumbnails")?:JSONArray();select(advanced,"Image / thumbnail size","imageUrl",listOf("" to "Source image")+(0 until thumbs.length()).map{thumbs.getJSONObject(it)}.filter{it.optString("url").startsWith("https://")}.map{it.getString("url") to "${it.optInt("width")} × ${it.optInt("height")}"},options.optString("imageUrl"))
  text(advanced,"File name (blank uses title)","filename",options.optString("filename"));check(advanced,"Accurate clip cuts (slower)","accurate");check(advanced,"Save thumbnail alongside media","thumbnail");check(advanced,"Save available subtitles","subtitles");text(advanced,"Subtitle languages, e.g. en,hi","subtitleLanguage",options.optString("subtitleLanguage","en"));check(advanced,"Automatic captions","autoSubtitles");check(advanced,"Embed subtitles in video","embedSubs");check(advanced,"Embed source metadata","embedMetadata")
  select(advanced,"Thumbnail format","thumbFormat",listOf("jpg","png","webp").map{it to it.uppercase()},options.optString("thumbFormat","jpg"))
  add(advanced,button("Read or save subtitles · TXT / SRT"){save();CaptionReader(this,jobs,id).show(parse(start.text.toString()),parse(end.text.toString())){time->player?.seekTo(time);scroll.smoothScrollTo(0,0)}})
  lateinit var verify:Button
  verify=button("Check full source size"){
   val p=patch()
   val picks=fun(key:String)=all.find{it.optString("format_id")==p.optString(key)}
   val video=picks("videoFormat")?:all.lastOrNull{it.optString("vcodec")!="none"}
   val sound=picks("audioTrack")?:all.lastOrNull{it.optString("vcodec")=="none" && it.optString("acodec")!="none"}
   val parts=when(output){
    "audio"->listOfNotNull(sound?:all.lastOrNull{it.optString("acodec")!="none"})
    "image"->listOf(JSONObject().put("url",p.optString("imageUrl").ifBlank{info.optString("thumbnail")}))
    else->listOfNotNull(video,if(video?.optString("acodec")=="none")sound else null)
   }.distinctBy{it.optString("url")}
   verify.isEnabled=false;verify.text="Checking source…"
   jobs.execute{
    val message=runCatching{
     require(parts.isNotEmpty())
     parts.joinToString(" + "){f->
      val size=f.optLong("filesize").takeIf{it>0}?:run{
       require(f.optString("protocol","https")=="https")
       SafeHttp.sourceBytes(f.getString("url"))
      }
      "%.3f MB".format(java.util.Locale.US,size/1000000.0)
     }
    }.getOrNull()
    runOnUiThread{
     if(!isFinishing && !isDestroyed){
      verify.isEnabled=true;verify.text="Check full source size"
      android.app.AlertDialog.Builder(this).setTitle("Full source size").setMessage(if(message==null)"The source did not report a size for these tracks." else message+"\n\nSource tracks before trimming or conversion. Automatic quality can change at download time.").setPositiveButton("OK",null).show()
     }
    }
   }
  };add(advanced,verify)
  add(advanced,label("Custom export",16f))
  add(advanced,label("Video → MP4 (Mbps), audio → MP3 (kbps). MB is approximate for media. Images keep proportions and use JPEG unless PNG or WebP is selected.",12f))
  select(advanced,"Target","targetMode",listOf("" to "Off · keep format","mb" to "Size in MB","rate" to "Bitrate","width" to "Image width (px)","height" to "Image height (px)"),options.optString("targetMode"))
  text(advanced,"Target value","targetValue",options.optString("targetValue")).doAfterTextChanged{updateEstimate()}
  (fields["targetMode"] as Spinner).onItemSelectedListener=listener{updateEstimate()}
  add(advanced,label("Playback controls",16f));val speed=select(advanced,"Preview speed","previewSpeed",listOf("0.25","0.5","0.75","1","1.25","1.5","2").map{it to "${it}×"},"1");fields.remove("previewSpeed");speed.onItemSelectedListener=listener{playbackSpeed=selectValues.getValue("previewSpeed")[speed.selectedItemPosition].toFloat();player?.setPlaybackSpeed(playbackSpeed)}
  val preview=select(advanced,"Preview only","previewLimit",listOf("0" to "Use chosen quality","360" to "Data saver · 360p","720" to "Balanced · 720p","1080" to "HD · 1080p"),"0")
  fields.remove("previewLimit")
  preview.onItemSelectedListener=listener{val limit=selectValues.getValue("previewLimit")[preview.selectedItemPosition].toInt();if(previewLimit!=limit){previewLimit=limit;load()}}
  add(advanced,button("Expand / restore preview"){playerView.layoutParams.height=if(playerView.height>dp(250))dp(200)else (resources.displayMetrics.heightPixels*.65).toInt();playerView.requestLayout()});add(advanced,button("Reload preview"){save();load()})
  add(advanced,button("Add selected range as a new clip"){require(output!="image"){"Select video or audio to create a clip"};save();val range=JSONObject().put("start",parse(start.text.toString())).put("end",parse(end.text.toString()).takeIf{it>0}?:duration);Store.createClips(id,JSONArray().put(range));status.text="Clip added to Downloads";Toast.makeText(this,"Clip added to Downloads",Toast.LENGTH_SHORT).show()})
  add(advanced,button("Save selection for later"){save();finish()});add(content,status,4)
  val footer=column().apply{setPadding(dp(16),dp(8),dp(16),dp(12));setBackgroundColor(surface)};download=button("Download",true){save();DownloadService.start(this,id);finish()};download.textSize=17f;add(footer,download,0);shell.addView(footer)
  onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){override fun handleOnBackPressed(){leave()}})
  for(spinner in listOf(quality,audio,imageFormat)){var old=spinner.selectedItemPosition;spinner.onItemSelectedListener=listener{val changed=old!=spinner.selectedItemPosition;old=spinner.selectedItemPosition;if(changed)attempt{save();load()};updateEstimate()}}
  applyOutput();showRange(options.optDouble("start")>0||options.optDouble("end")>0);updateRange();handler.post(watch);load()
 }
 private fun stepFrame(direction:Int){
  val p=player?:return
  val fps=p.videoFormat?.frameRate?.takeIf{it>0}?:30f
  selectedPlayback=false;p.pause();p.seekTo((p.currentPosition+direction*Math.round(1000f/fps)).coerceAtLeast(0))
 }
 private fun listener(action:()->Unit)=object:AdapterView.OnItemSelectedListener{override fun onItemSelected(p:AdapterView<*>?,v:View?,i:Int,l:Long){action()};override fun onNothingSelected(p:AdapterView<*>?){}}
 private fun switchOutput(mode:String){if(mode==output)return;val old=output;output=mode;(fields["targetMode"] as Spinner).setSelection(0);try{save();applyOutput();load()}catch(e:Exception){output=old;applyOutput();throw e}}
 private fun applyOutput(){for((mode,b) in mediaButtons){b.background=shape(if(mode==output)accent else wash);b.setTextColor(if(mode==output&&!dark)Color.WHITE else if(mode==output)Color.parseColor("#112C52")else ink);b.isSelected=mode==output};modeRows["videoFormat"]?.visibility=if(output=="video")View.VISIBLE else View.GONE;modeRows["audioTrack"]?.visibility=if(output!="image")View.VISIBLE else View.GONE;modeRows["imageOutput"]?.visibility=if(output=="image")View.VISIBLE else View.GONE;for(key in listOf("container","audioOutput","bitrate"))modeRows[key]?.visibility=if((key=="container"&&output=="video")||(key!="container"&&output=="audio"))View.VISIBLE else View.GONE;rangePanel.visibility=if(output=="image")View.GONE else View.VISIBLE;playerView.visibility=if(output=="image")View.GONE else View.VISIBLE;imageView.visibility=if(output=="image")View.VISIBLE else View.GONE;fullButton.text=if(output=="audio")"Full audio"else "Full video";updateEstimate()}
 private fun showRange(visible:Boolean){rangeFields.visibility=if(visible)View.VISIBLE else View.GONE;fullButton.background=shape(if(visible)wash else accent);clipButton.background=shape(if(visible)accent else wash);fullButton.setTextColor(if(!visible&&!dark)Color.WHITE else ink);clipButton.setTextColor(if(visible&&!dark)Color.WHITE else ink);updateRange()}
 private fun parse(text:String)=MediaTools.seconds(text)
 private fun formatTime(value:Double):String {val millis=Math.round(value*1000).coerceAtLeast(0);return "%02d:%02d.%03d".format(java.util.Locale.US,millis/60000,(millis/1000)%60,millis%1000)}
 private fun updateRange(){selectedPlayback=false;if(!::start.isInitialized||!::end.isInitialized)return;val s=runCatching{parse(start.text.toString())}.getOrNull();val e=runCatching{parse(end.text.toString())}.getOrNull();if(s==null||e==null||runCatching{Safety.range(s,e,duration)}.isFailure){selectedLabel.text="Check start and end time";return};val stop=e.takeIf{it>0}?:duration;selectedLabel.text=if(stop>s)"${formatTime(stop-s)} selected"else "Full length";rangeView.setRange(duration,s,stop);updateEstimate()}
 private fun patch():JSONObject{val result=JSONObject().put("output",output);for((key,view) in fields){val value:Any=when(view){is CheckBox->view.isChecked;is Spinner->selectValues.getValue(key)[view.selectedItemPosition].let{if(key=="bitrate")it.toInt()else it};is EditText->if(key=="start"||key=="end")parse(view.text.toString())else view.text.toString();else->continue};result.put(key,value)};return result}
 private fun save(){val p=patch();if(info.optDouble("duration",0.0)<=0 && duration>0)Store.update(id){it.getJSONObject("info").put("duration",duration)};Safety.range(p.getDouble("start"),p.getDouble("end"),duration);Store.patch(id,p);options=p}
 private fun leave(){try{save();finish()}catch(e:Exception){android.app.AlertDialog.Builder(this).setTitle("Check your selection").setMessage(e.message).setPositiveButton("Keep editing",null).setNegativeButton("Discard changes"){_,_->finish()}.show()}}
 override fun onSaveInstanceState(outState:Bundle){runCatching{outState.putString("draft",patch().toString())};super.onSaveInstanceState(outState)}
 private fun updateEstimate(){if(!::download.isInitialized)return;download.text="Download"
  val target=(fields["targetMode"] as Spinner).selectedItemPosition
  if(target>0){
   val value=(fields["targetValue"] as EditText).text.toString().toDoubleOrNull()?:return
   if(target==1)download.text="Download · ~"+value+" MB"
   if(target==2)download.text="Download · "+value+if(output=="audio")" kbps" else " Mbps"
   return
  }
  if(output=="image")return;val fs=info.optJSONArray("formats")?:return;val list=(0 until fs.length()).map{fs.getJSONObject(it)};val v=list.find{it.optString("format_id")==selectValues["videoFormat"]?.getOrNull(quality.selectedItemPosition)};val a=list.find{it.optString("format_id")==selectValues["audioTrack"]?.getOrNull(audio.selectedItemPosition)}
  fun bytes(f:JSONObject?)=f?.optDouble("filesize",0.0)?.takeIf{it>0}?:f?.optDouble("filesize_approx",0.0)?:0.0
  val video=v?:list.lastOrNull{it.optString("vcodec","none")!="none"}
  val sound=a?:list.lastOrNull{it.optString("acodec","none")!="none" && it.optString("vcodec")=="none"}
  val total=if(output=="audio")bytes(sound)else bytes(video)+if(video?.optString("acodec","none")=="none")bytes(sound)else 0.0;if(total<=0)return;val s=runCatching{parse(start.text.toString())}.getOrDefault(0.0);val e=runCatching{parse(end.text.toString())}.getOrDefault(0.0).takeIf{it>0}?:duration;val factor=if(duration>0)((e-s)/duration).coerceIn(0.0,1.0)else 1.0;download.text="Download · ~%.1f MB".format(java.util.Locale.US,total*factor/1000000)}
 private fun load(){Engine.stopped.remove("preview-$id");val token=++generation;selectedPlayback=false;playerView.player=null;player?.release();player=null;status.text="Loading preview…";jobs.execute{try{val media=Engine.preview(id,previewLimit);if(media.has("image")){val bitmap=Thumbnail.bitmap(media.getString("image"));runOnUiThread{if(isFinishing||token!=generation){bitmap.recycle();return@runOnUiThread};imageView.setImageBitmap(bitmap);status.text="Image preview"};return@execute};runOnUiThread{if(isFinishing||token!=generation)return@runOnUiThread;val headers=media.optJSONObject("headers")?:JSONObject();val map=mutableMapOf<String,String>();for(k in headers.keys())if(k.lowercase() in setOf("user-agent","referer","origin"))map[k]=headers.getString(k);val factory=DefaultMediaSourceFactory(this).setDataSourceFactory(OkHttpDataSource.Factory(SafeHttp.client).setDefaultRequestProperties(map));val first=factory.createMediaSource(MediaItem.fromUri(media.getString("video")));val source=if(media.has("audio"))MergingMediaSource(first,factory.createMediaSource(MediaItem.fromUri(media.getString("audio"))))else first;val p=ExoPlayer.Builder(this).setSeekBackIncrementMs(5000).setSeekForwardIncrementMs(5000).build();player=p;p.setPlaybackSpeed(playbackSpeed);playerView.player=p;p.addListener(object:Player.Listener{override fun onPlayerError(error:PlaybackException){status.text="Preview unavailable. Try another quality, reload, or download the file."};override fun onPlaybackStateChanged(state:Int){if(state==Player.STATE_READY&&duration<=0&&p.duration>0){duration=p.duration/1000.0;updateRange()};status.text=when(state){Player.STATE_BUFFERING->"Buffering…";Player.STATE_READY->"Preview ready · seek with the player controls";else->status.text}}});p.setMediaSource(source);p.prepare();playerView.showController()}}catch(e:Exception){runOnUiThread{if(!isFinishing&&token==generation)status.text=(e.message?:"Preview unavailable").takeLast(200)}}}}
 override fun onKeyDown(key:Int,event:KeyEvent):Boolean{val p=player?:return super.onKeyDown(key,event);if(currentFocus is EditText)return super.onKeyDown(key,event);when(key){KeyEvent.KEYCODE_SPACE->{if(event.repeatCount==0)if(p.isPlaying)p.pause()else p.play()};KeyEvent.KEYCODE_DPAD_LEFT->p.seekBack();KeyEvent.KEYCODE_DPAD_RIGHT->p.seekForward();else->return super.onKeyDown(key,event)};return true}
 override fun onStop(){player?.pause();super.onStop()}
 override fun onDestroy(){generation++;handler.removeCallbacks(watch);if(::playerView.isInitialized)playerView.player=null;player?.release();if(::id.isInitialized)Engine.cancel("preview-$id");jobs.shutdownNow();super.onDestroy()}
}




