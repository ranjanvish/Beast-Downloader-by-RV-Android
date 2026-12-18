package com.rv.bistdownloader

import android.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import android.content.ClipboardManager
import android.content.ClipData
import android.widget.*
import androidx.activity.ComponentActivity
import java.io.File
import java.util.concurrent.Executor

class CaptionReader(private val activity:ComponentActivity,private val jobs:Executor,private val id:String){
 fun show(from:Double,to:Double,seek:(Long)->Unit){
  val row=Store.get(id)
  val info=row.getJSONObject("info")
  val panel=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(36,16,36,16)}
  val tracks=mutableListOf<Pair<String,Boolean>>()
  for(auto in listOf(false,true)){
   val names=info.optJSONObject(if(auto)"automatic_captions" else "subtitles")?.keys()?.asSequence().orEmpty()
   for(name in names)if(name.matches(Regex("[A-Za-z0-9-]{1,32}")) && name!="live_chat")tracks.add(name to auto)
  }
  val language=EditText(activity).apply{hint="Language code";setSingleLine();setText(row.getJSONObject("options").optString("subtitleLanguage","en").substringBefore(','))}
  val automatic=CheckBox(activity).apply{text="Automatic captions"}
  if(tracks.isNotEmpty()){
   val picker=Spinner(activity)
   picker.adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_dropdown_item,tracks.map{it.first+if(it.second)" · Auto" else " · Uploaded"})
   picker.setSelection(tracks.indexOfFirst{it.first==language.text.toString()}.coerceAtLeast(0))
   picker.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{
    override fun onNothingSelected(parent:AdapterView<*>?){}
    override fun onItemSelected(parent:AdapterView<*>?,view:android.view.View?,i:Int,l:Long){language.setText(tracks[i].first);automatic.isChecked=tracks[i].second}
   }
   panel.addView(picker)
  }
  panel.addView(language);panel.addView(automatic)
  val clip=CheckBox(activity).apply{text="Selected range only";isEnabled=from>0||to>0;isChecked=isEnabled}
  panel.addView(clip)
  val status=TextView(activity).apply{text="Choose a source track to read or export."}
  val button=Button(activity).apply{text="Load captions";isAllCaps=false}
  panel.addView(button);panel.addView(status)
  val dialog=AlertDialog.Builder(activity).setTitle("Subtitles & transcript").setView(panel).setNegativeButton("Close",null).show()
  button.setOnClickListener{
   val lang=language.text.toString().trim()
   if(!lang.matches(Regex("[A-Za-z0-9-]{1,32}"))){status.text="Enter one language, e.g. hi or en";return@setOnClickListener}
   val start=if(clip.isChecked)from else 0.0
   val end=if(clip.isChecked)to else 0.0
   val auto=automatic.isChecked
   button.isEnabled=false;status.text="Fetching captions…"
   jobs.execute{
    val result=runCatching{
     Engine.init(activity)
     val dir=java.nio.file.Files.createTempDirectory(activity.cacheDir.toPath(),"captions-").toFile()
     try{
      val req=Engine.request(row.getString("url")).apply{
       addOption("--skip-download");addOption(if(auto)"--write-auto-subs" else "--write-subs")
       addOption("--sub-langs","^"+lang+"$");addOption("--sub-format","srt/vtt/best")
       addOption("--convert-subs","srt");addOption("-o",File(dir,"track.%(ext)s").path)
      }
      NativeEngine.execute(req)
      val file=dir.listFiles().orEmpty().firstOrNull{it.extension=="srt" && Safety.safeExport(it,dir)}?:error("No captions for this language. Try another track.")
      require(file.length()<=4000000){"Caption file is too large"}
      MediaTools.captions(file.readText(),start,end).also{require(it.isNotEmpty()){"No captions in this range"}}
     }finally{dir.deleteRecursively()}
    }
    activity.runOnUiThread{
     if(!dialog.isShowing||activity.isDestroyed)return@runOnUiThread
     button.isEnabled=true
     result.onFailure{status.text=it.message?.takeLast(180)}.onSuccess{cues->
      dialog.dismiss()
      reader(cues,start,lang,seek)
     }
    }
   }
  }
 }
 private fun reader(cues:List<MediaTools.Cue>,offset:Double,lang:String,seek:(Long)->Unit){
  val box=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(32,8,32,8)}
  val search=EditText(activity).apply{hint="Search captions";setSingleLine()};box.addView(search)
  val list=ListView(activity)
  val adapter=ArrayAdapter(activity,android.R.layout.simple_list_item_1,cues.map{MediaTools.clock(it.from)+"  "+it.text})
  list.adapter=adapter;box.addView(list,LinearLayout.LayoutParams(-1,(activity.resources.displayMetrics.heightPixels*.4).toInt()))
  val actions=LinearLayout(activity);box.addView(actions)
  val dialog=AlertDialog.Builder(activity).setTitle("Transcript · "+lang).setView(box).setNegativeButton("Close",null).show()
  search.doAfterTextChanged{adapter.filter.filter(it.toString())}
  list.setOnItemClickListener{_,_,i,_->val t=adapter.getItem(i)!!.substringBefore("  ").replace(',','.');seek(((MediaTools.seconds(t)+offset)*1000).toLong());dialog.dismiss()}
  for(label in listOf("Copy","TXT","SRT")){
   val btn=Button(activity).apply{text=label;isAllCaps=false}
   actions.addView(btn,LinearLayout.LayoutParams(0,-2,1f))
   btn.setOnClickListener{
    val content=MediaTools.render(cues,label!="SRT")
    if(label=="Copy"){
     if(content.length>100000){Toast.makeText(activity,"Save as TXT for a long transcript",Toast.LENGTH_LONG).show();return@setOnClickListener}
     activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Transcript",content))
    }else{
     btn.isEnabled=false
     jobs.execute{
      val msg=runCatching{
       val file=File.createTempFile("captions-","."+label.lowercase(),activity.cacheDir)
       try{file.writeText(content);Engine.publish(file,Store.get(id).getString("title")+"-"+lang,id)}finally{file.delete()}
       "Saved "+label
      }.getOrElse{it.message?:"Export failed"}
      activity.runOnUiThread{btn.isEnabled=true;Toast.makeText(activity,msg,Toast.LENGTH_LONG).show()}
     }
    }
   }
  }
 }
}
