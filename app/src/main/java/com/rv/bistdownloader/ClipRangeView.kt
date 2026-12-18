package com.rv.bistdownloader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Two touch handles, backed by labelled editable fields for accessible precise input. */
class ClipRangeView(context:Context,private val accent:Int,private val track:Int):View(context){
 private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
 private val d=resources.displayMetrics.density
 private var duration=0.0
 private var start=0.0
 private var end=0.0
 private var draggingStart=true
 var onChange:((Double,Double,Boolean)->Unit)?=null
 init{isClickable=true}
 fun setRange(total:Double,from:Double,to:Double){duration=total;start=from;end=to;isEnabled=total>0;invalidate()}
 private fun x(value:Double)=24*d+((width-48*d)*(if(duration>0)value/duration else 0.0)).toFloat()
 override fun onDraw(canvas:Canvas){super.onDraw(canvas);val y=height/2f;paint.strokeWidth=6*d;paint.strokeCap=Paint.Cap.ROUND;paint.color=track;paint.alpha=70;canvas.drawLine(24*d,y,width-24*d,y,paint);paint.alpha=255;paint.color=accent;canvas.drawLine(x(start),y,x(end),y,paint);for(v in listOf(start,end)){paint.color=accent;canvas.drawCircle(x(v),y,11*d,paint);paint.color=android.graphics.Color.WHITE;canvas.drawCircle(x(v),y,8*d,paint)}}
 override fun onTouchEvent(event:MotionEvent):Boolean{if(duration<=0)return false;when(event.actionMasked){MotionEvent.ACTION_DOWN->{draggingStart=abs(event.x-x(start))<=abs(event.x-x(end));parent.requestDisallowInterceptTouchEvent(true)};MotionEvent.ACTION_UP->{parent.requestDisallowInterceptTouchEvent(false);performClick()};MotionEvent.ACTION_CANCEL->{parent.requestDisallowInterceptTouchEvent(false);return true}};if(event.actionMasked in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP)){val value=((event.x-24*d)/(width-48*d)).toDouble().coerceIn(0.0,1.0)*duration;val gap=minOf(.01,duration);if(draggingStart)start=value.coerceIn(0.0,(end-gap).coerceAtLeast(0.0))else end=value.coerceIn((start+gap).coerceAtMost(duration),duration);onChange?.invoke(start,end,draggingStart);invalidate()};return true}
 override fun performClick():Boolean{super.performClick();return true}
}
