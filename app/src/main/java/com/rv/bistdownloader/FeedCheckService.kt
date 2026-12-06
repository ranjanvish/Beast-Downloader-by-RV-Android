package com.rv.bistdownloader

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class FeedCheckService : JobService() {
 private val executor = Executors.newSingleThreadExecutor()
 private val cancelled = AtomicBoolean(false)
 override fun onStartJob(params: JobParameters): Boolean {
  cancelled.set(false)
  Engine.stopped.remove("scheduled-feeds")
  executor.execute {
   var failed = false
   val feeds = synchronized(Store) {
    Store.settings.optJSONObject("subscriptions")?.keys()?.asSequence()?.toList().orEmpty()
   }
   for (url in feeds) {
    if (cancelled.get()) break
    try {
     val links = Engine.playlist(url, "scheduled-feeds")
     if (!cancelled.get()) synchronized(Store) {
      if (Store.settings.optJSONObject("subscriptions")?.has(url) == true) Store.importFeed(url, links)
     }
    } catch (error: Exception) { failed = true }
   }
   if (!cancelled.get()) jobFinished(params, failed)
  }
  return true
 }
 override fun onStopJob(params: JobParameters): Boolean {
  cancelled.set(true)
  Engine.cancel("scheduled-feeds")
  return true
 }
 override fun onDestroy() { executor.shutdownNow(); super.onDestroy() }
 companion object {
  private const val JOB_ID = 310
  fun schedule(context: Context) {
   val scheduler = context.getSystemService(JobScheduler::class.java)
   if (!Store.settings.optBoolean("checkSubscriptions")) { scheduler.cancel(JOB_ID); return }
   val network = if (Store.settings.optBoolean("wifiOnly")) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
   val existing = scheduler.getPendingJob(JOB_ID)
   if (existing != null && existing.networkType == network) return
   val job = JobInfo.Builder(JOB_ID, ComponentName(context, FeedCheckService::class.java))
    .setPeriodic(6 * 60 * 60 * 1000L)
    .setRequiredNetworkType(network)
    .setRequiresBatteryNotLow(true)
    .setPersisted(true)
    .build()
   scheduler.schedule(job)
  }
 }
}
