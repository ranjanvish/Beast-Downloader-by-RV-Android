package com.rv.bistdownloader

import android.os.Bundle
import androidx.core.widget.doAfterTextChanged
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.KeyEvent
import android.widget.*
import android.graphics.Color
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.ui.PlayerView
import org.json.JSONObject
import java.util.concurrent.Executors

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PreviewActivity:ComponentActivity(){
 private lateinit var id:String
 private lateinit var root:LinearLayout
 private lateinit var status:TextView
 private lateinit var playerView:PlayerView
 private var player:ExoPlayer?=null
 private lateinit var start:EditText
 private lateinit var end:EditText
 private lateinit var startSlider:SeekBar
 private lateinit var endSlider:SeekBar
 private lateinit var videos:Spinner
 private lateinit var audios:Spinner
 private var videoIds=listOf<String>()
 private var audioIds=listOf<String>()
 private val jobs=Executors.newSingleThreadExecutor()
 private val handler=Handler(Looper.getMainLooper())
 private var selectedPlayback=false
 private var selectedEnd=0L
 private var duration=0.0
 private var loadGeneration=0
 private val watch=object:Runnable{override fun run(){val p=player;if(p!=null&&selectedPlayback&&p.currentPosition>=selectedEnd){p.pause();p.seekTo(selectedEnd);selectedPlayback=false};handler.postDelayed(this,60)}}
 private val dark get() = when(intent.getStringExtra("theme")){"dark"->true;"light"->false;else->(resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES}
 private val ink get() = Color.parseColor(if(dark)"#E7EDF7" else "#172437")
 private val background get() = Color.parseColor(if(dark)"#10151D" else "#F6F8FC")
 private val accent get() = Color.parseColor(if(dark)"#A8C7FA" else "#185ABC")
 private fun label(text:String)=TextView(this).apply{this.text=text;textSize=14f;setTextColor(ink);setPadding(0,12,0,6)}
 private fun button(text:String,run:()->Unit)=Button(this).apply{this.text=text;isAllCaps=false;setTextColor(accent);minHeight=(48*resources.displayMetrics.density).toInt();backgroundTintList=android.content.res.ColorStateList.valueOf(Color.parseColor(if(dark)"#263956" else "#E9F0FD"));setOnClickListener{try{run()}catch(e:Exception){status.text=e.message}}}
 override fun onCreate(state:Bundle?){super.onCreate(state);id=intent.getStringExtra("id")?:run{finish();return};val row=runCatching{Store.get(id)}.getOrElse{finish();return};val info=row.getJSONObject("info");duration=info.optDouble("duration",0.0)
  window.decorView.setOnApplyWindowInsetsListener{v,i->v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom);i.consumeSystemWindowInsets()}
  val scroll=ScrollView(this);root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;val pad=(20*resources.displayMetrics.density).toInt();setPadding(pad,16,pad,24);setBackgroundColor(this@PreviewActivity.background)};scroll.addView(root);setContentView(scroll)
  root.addView(ImageView(this).apply{setImageResource(R.drawable.rv_logo);contentDescription="RV logo"},LinearLayout.LayoutParams((48*resources.displayMetrics.density).toInt(),(48*resources.displayMetrics.density).toInt()))
  root.addView(button("‹  Back to downloads"){finish()});root.addView(label(row.getString("title")).apply{textSize=20f})
  status=label("Preparing secure preview…");root.addView(status)
  playerView=PlayerView(this);root.addView(playerView,LinearLayout.LayoutParams(-1,(resources.displayMetrics.heightPixels*0.38).toInt()))
  val options=row.getJSONObject("options")
  if(options.getString("output")=="image"){
   playerView.visibility=View.GONE
   val image=ImageView(this).apply{adjustViewBounds=true};root.addView(image,LinearLayout.LayoutParams(-1,-2));jobs.execute{try{val conn=Engine.connect(options.optString("imageUrl").ifBlank{info.getString("thumbnail")});val bytes=conn.inputStream.use{input->val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=30*1024*1024){"Image too large to preview"};out.write(buffer,0,n)};out.toByteArray()};conn.disconnect();val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds);val decode=BitmapFactory.Options().apply{inSampleSize=Safety.imageSample(bounds.outWidth,bounds.outHeight)};val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,decode)?:error("Cannot preview image");runOnUiThread{image.setImageBitmap(bitmap);status.text="Image preview"}}catch(e:Exception){runOnUiThread{status.text=e.message}}};root.addView(button("Download image"){DownloadService.start(this,id);finish()});return
  }
  root.addView(button("⛶  Expand / restore player"){playerView.layoutParams.height=if(playerView.layoutParams.height>resources.displayMetrics.heightPixels/2)(resources.displayMetrics.heightPixels*.38).toInt() else (resources.displayMetrics.heightPixels*.8).toInt();playerView.requestLayout()})
  val fs=info.getJSONArray("formats");val all=(0 until fs.length()).map{fs.getJSONObject(it)}
  fun choices(items:List<JSONObject>,key:String,title:String):Spinner {root.addView(label(title));val spinner=Spinner(this);val labels=listOf("Automatic")+items.map{f->if(key=="videoFormat")"${f.optInt("width")} × ${f.optInt("height")} · ${f.optString("ext")} · ${f.optInt("fps")} fps" else "${f.optString("language","Source")} · ${f.optString("ext")} · ${f.optDouble("abr",0.0).toInt()} kbps"};spinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,labels);val ids=listOf("")+items.map{it.getString("format_id")};if(key=="videoFormat")videoIds=ids else audioIds=ids;spinner.setSelection(ids.indexOf(options.optString(key)).coerceAtLeast(0));root.addView(spinner);return spinner}
  videos=choices(all.filter{it.optString("vcodec","none")!="none"},"videoFormat","Resolution")
  audios=choices(all.filter{it.optString("acodec","none")!="none"},"audioTrack","Audio language / track")
  root.addView(button("Apply quality & reload preview"){save();load()})
  root.addView(label("Trim range · seconds or HH:MM:SS"))
  start=EditText(this).apply{hint="Start time";setSingleLine();setText(options.getDouble("start").toString())};end=EditText(this).apply{hint="End time (blank = full video)";setSingleLine();setText(if(options.getDouble("end")>0)options.getDouble("end").toString() else "")};root.addView(start);root.addView(end)
  fun slider(field:EditText,initial:Double):SeekBar {val bar=SeekBar(this).apply{max=(duration*100).toInt().coerceAtLeast(1);progress=(initial*100).toInt()};bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(b:SeekBar,v:Int,user:Boolean){if(user){selectedPlayback=false;field.setText("${v/100.0}");player?.seekTo(v*10L)}};override fun onStartTrackingTouch(b:SeekBar){player?.pause()};override fun onStopTrackingTouch(b:SeekBar){}});root.addView(bar);return bar}
  root.addView(label("Start"));startSlider=slider(start,options.getDouble("start"));root.addView(label("End"));endSlider=slider(end,options.getDouble("end").let{if(it>0)it else duration})
  fun syncTime(field:EditText,bar:SeekBar,isEnd:Boolean){field.doAfterTextChanged { text->
   selectedPlayback=false
   val value=if(isEnd&&text.isNullOrBlank())duration else runCatching{parse(text.toString())}.getOrNull()
   if(value!=null&&value.isFinite()&&value>=0)bar.progress=(value*100).toInt().coerceIn(0,bar.max)
  }}
  syncTime(start,startSlider,false);syncTime(end,endSlider,true)
  val marks=LinearLayout(this);marks.addView(button("Set start here"){val s=(player?.currentPosition?:0)/1000.0;start.setText(s.toString());startSlider.progress=(s*100).toInt()},LinearLayout.LayoutParams(0,-2,1f));marks.addView(button("Set end here"){val s=(player?.currentPosition?:0)/1000.0;end.setText(s.toString());endSlider.progress=(s*100).toInt()},LinearLayout.LayoutParams(0,-2,1f));root.addView(marks)
  root.addView(button("▶  Play selected range"){save();val from=parse(start.text.toString());selectedEnd=(parse(end.text.toString()).let{if(it>0)it else duration}*1000).toLong();player?.seekTo((from*1000).toLong());selectedPlayback=true;player?.play()})
  root.addView(label("Playback speed"));val speed=Spinner(this);val rates=listOf(.25f,.5f,.75f,1f,1.25f,1.5f,2f);speed.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,rates.map{"${it}×"});speed.setSelection(3);speed.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onItemSelected(p:AdapterView<*>?,v:View?,i:Int,l:Long){player?.setPlaybackSpeed(rates[i])};override fun onNothingSelected(p:AdapterView<*>?){}};root.addView(speed)
  root.addView(button("Reset to full video"){start.setText("0");end.setText("");startSlider.progress=0;endSlider.progress=endSlider.max;save()})
  root.addView(button("Add this range as a new clip"){save();val range=JSONObject().put("start",parse(start.text.toString())).put("end",parse(end.text.toString()).let{if(it>0)it else duration});Store.createClips(id,org.json.JSONArray().put(range));status.text="Clip added to your queue"})
  root.addView(button("Save selection"){save();status.text="Selection saved"})
  root.addView(button("↓  Download selected range"){save();DownloadService.start(this,id);finish()})
  handler.post(watch);load()
 }
 private fun parse(text:String):Double{if(text.isBlank())return 0.0;val parts=text.split(':');require(parts.size<=3);return parts.fold(0.0){a,v->a*60+v.toDouble()}}
 private fun save(){val s=parse(start.text.toString());val e=parse(end.text.toString());Safety.range(s,e,duration);Store.patch(id,JSONObject().put("start",s).put("end",e).put("videoFormat",videoIds[videos.selectedItemPosition]).put("audioTrack",audioIds[audios.selectedItemPosition]))}
 private fun load(){Engine.stopped.remove("preview-$id");val generation=++loadGeneration;player?.release();player=null;status.text="Loading preview…";jobs.execute{try{val media=Engine.preview(id);runOnUiThread{if(isFinishing||generation!=loadGeneration)return@runOnUiThread;val headers=media.getJSONObject("headers");val map=mutableMapOf<String,String>();for(k in headers.keys()){if(k.lowercase() in setOf("user-agent","referer","origin"))map[k]=headers.getString(k)};val http=OkHttpDataSource.Factory(SafeHttp.client).setDefaultRequestProperties(map);val factory=DefaultMediaSourceFactory(this).setDataSourceFactory(http);val first=factory.createMediaSource(MediaItem.fromUri(media.getString("video")));val source=if(media.has("audio"))MergingMediaSource(first,factory.createMediaSource(MediaItem.fromUri(media.getString("audio"))))else first;val p=ExoPlayer.Builder(this).setSeekBackIncrementMs(5000).setSeekForwardIncrementMs(5000).build();player=p;playerView.player=p;p.addListener(object:Player.Listener{override fun onPlayerError(error:PlaybackException){status.text="Preview could not play. Try another quality or download first."};override fun onPlaybackStateChanged(state:Int){if(state==Player.STATE_READY && duration<=0 && p.duration>0){duration=p.duration/1000.0;startSlider.max=(duration*100).toInt();endSlider.max=startSlider.max;endSlider.progress=endSlider.max};status.text=when(state){Player.STATE_BUFFERING->"Buffering…";Player.STATE_READY->"Ready · use the player controls to seek";else->status.text}}});p.setMediaSource(source);p.prepare()}}catch(e:Exception){runOnUiThread{if(!isFinishing)status.text=(e.message?:"Preview unavailable").takeLast(250)}}}}
 override fun onKeyDown(key:Int,event:KeyEvent):Boolean{val p=player?:return super.onKeyDown(key,event);if(currentFocus is EditText)return super.onKeyDown(key,event);when(key){KeyEvent.KEYCODE_SPACE->{if(event.repeatCount==0)if(p.isPlaying)p.pause()else p.play()};KeyEvent.KEYCODE_DPAD_LEFT->p.seekBack();KeyEvent.KEYCODE_DPAD_RIGHT->p.seekForward();else->return super.onKeyDown(key,event)};return true}
 override fun onStop(){player?.pause();super.onStop()}
 override fun onDestroy(){loadGeneration++;handler.removeCallbacks(watch);if(::playerView.isInitialized)playerView.player=null;player?.release();if(::id.isInitialized)Engine.cancel("preview-$id");jobs.shutdownNow();super.onDestroy()}
}
