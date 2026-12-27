package com.elvano.tvclient

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Build
import android.provider.Settings
import android.util.Log

data class HdmiInput(val inputId:String,val label:String,val type:Int,val passthrough:Boolean,val portNumber:Int=0)
data class HdmiResult(val status:String,val message:String,val inputId:String="",val methodUsed:String="NONE",val exception:String="")
data class HdmiDiagnostics(val model:String,val manufacturer:String,val androidVersion:String,val sdk:Int,val overlayGranted:Boolean,val foregroundServiceActive:Boolean,val rawInputs:List<HdmiInput>,val candidatePackages:List<String>,val candidateActivities:List<String>)

class HdmiController(context:Context) {
 private val appContext=context.applicationContext
 private val prefs=appContext.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
 private val inputManager get()=appContext.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
 fun isAutoSwitchEnabled()=prefs.getBoolean(KEY_AUTO_SWITCH,false)
 fun shouldReturnToStandby()=prefs.getBoolean(KEY_RETURN_STANDBY,true)
 fun selectedInputId()=prefs.getString(KEY_SELECTED_INPUT,"").orEmpty()
 fun fallbackPackage()=prefs.getString(KEY_FALLBACK_PACKAGE,"").orEmpty()
 fun fallbackActivity()=prefs.getString(KEY_FALLBACK_ACTIVITY,"").orEmpty()
 fun lastDiagnosticLog()=prefs.getString(KEY_LAST_LOG,"Belum ada pengujian HDMI.").orEmpty()
 fun saveSettings(autoSwitch:Boolean,inputId:String,returnStandby:Boolean,fallbackPackage:String,fallbackActivity:String="") {
  prefs.edit().putBoolean(KEY_AUTO_SWITCH,autoSwitch).putString(KEY_SELECTED_INPUT,inputId).putBoolean(KEY_RETURN_STANDBY,returnStandby)
   .putString(KEY_FALLBACK_PACKAGE,fallbackPackage.trim()).putString(KEY_FALLBACK_ACTIVITY,fallbackActivity.trim()).apply()
 }
 fun discoverInputs():List<HdmiInput> = try {
  inputManager?.tvInputList.orEmpty().filter{it.type==TvInputInfo.TYPE_HDMI || it.isPassthroughInput}.map{
   val label=it.loadLabel(appContext)?.toString()?.takeIf{v->v.isNotBlank()}?:"HDMI input"
   HdmiInput(it.id,label,it.type,it.isPassthroughInput,portNumber("$label ${it.id}"))
  }.distinctBy{it.inputId}.sortedWith(compareBy<HdmiInput>{if(it.portNumber>0)it.portNumber else Int.MAX_VALUE}.thenBy{it.label.lowercase()}.thenBy{it.inputId})
   .also{list->list.forEach{Log.i(TAG,"TIF label=${it.label} id=${it.inputId} type=${it.type} passthrough=${it.passthrough}")}}
 } catch(e:Exception){record("SCAN TIF EXCEPTION:\n${e.stackTraceToString()}");emptyList()}
 fun diagnostics():HdmiDiagnostics {
  val raw=try{inputManager?.tvInputList.orEmpty().map{val l=it.loadLabel(appContext)?.toString()?: "(label kosong)";HdmiInput(it.id,l,it.type,it.isPassthroughInput,portNumber("$l ${it.id}") )}}catch(e:Exception){record("tvInputList gagal:\n${e.stackTraceToString()}");emptyList()}
  val pkgs=try{@Suppress("DEPRECATION") appContext.packageManager.getInstalledPackages(PackageManager.GET_SERVICES).mapNotNull{p->
   val n=p.packageName;val svc=p.services.orEmpty().any{it.name.contains("TvInput",true)||it.name.contains("InputService",true)}
   if(n.contains("live",true)||n.contains("tv",true)||n.contains("source",true)||n.contains("hdmi",true)||svc) n+(if(svc)" [TV INPUT SERVICE]" else "") else null
  }.distinct().sorted()}catch(e:Exception){listOf("PackageManager error: ${e.message}")}
  val activities=try{pkgs.mapNotNull{entry->
   val packageName=entry.substringBefore(" [")
   @Suppress("DEPRECATION") val info=appContext.packageManager.getPackageInfo(packageName,PackageManager.GET_ACTIVITIES)
   info.activities.orEmpty().filter{it.enabled&&it.exported}.map{"$packageName/${it.name} [exported]"}
  }.flatten().distinct().sorted()}catch(e:Exception){listOf("Gagal membaca Activity OEM: ${e.message}")}
  return HdmiDiagnostics(Build.MODEL.orEmpty(),Build.MANUFACTURER.orEmpty(),Build.VERSION.RELEASE.orEmpty(),Build.VERSION.SDK_INT,
   Build.VERSION.SDK_INT<23||Settings.canDrawOverlays(appContext),BillingOverlayService.isRunning,raw,pkgs,activities)
 }
 fun switchOnSessionStart():HdmiResult=if(!isAutoSwitchEnabled())finish(HdmiResult("UNSUPPORTED","Auto-switch HDMI tidak diaktifkan.",methodUsed="SKIPPED")) else switchSelectedInput(true)
 fun switchSelectedInput(fromBackground:Boolean=true):HdmiResult {
  val id=selectedInputId();if(id.isBlank())return finish(HdmiResult("FAILED","Input HDMI belum dipilih."))
  val input=discoverInputs().firstOrNull{it.inputId==id}?:return finish(HdmiResult("UNSUPPORTED","inputId tersimpan tidak ditemukan pada TvInputManager. Scan ulang.",id))
  val tif=launchTif(input,fromBackground);if(tif.status=="OK")return tif
  val oem=launchOem(id,"TIF gagal: ${tif.message}",fromBackground,tif.exception)
  return if(oem.status=="OK")oem else finish(HdmiResult(if(tif.status=="UNSUPPORTED"&&oem.status=="UNSUPPORTED")"UNSUPPORTED" else "FAILED",
   "Tier 1 TIF: ${tif.message}\nTier 2 OEM: ${oem.message}",id,"TIF+OEM",listOf(tif.exception,oem.exception).filter{it.isNotBlank()}.joinToString("\n")))
 }
 fun testTif(id:String,fromBackground:Boolean=false):HdmiResult {
  val input=discoverInputs().firstOrNull{it.inputId==id}?:return finish(HdmiResult("UNSUPPORTED","inputId tidak ada di TvInputManager.",id,"TIF"))
  return launchTif(input,fromBackground)
 }
 fun testOem(id:String,fromBackground:Boolean=false)=launchOem(id,"Uji Intent OEM",fromBackground,"")
 private fun launchTif(input:HdmiInput,background:Boolean):HdmiResult {
  if(!input.passthrough)return finish(HdmiResult("UNSUPPORTED","Input bukan passthrough (isPassthroughInput=false).",input.inputId,"TIF"))
  if(background&&Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(appContext))return finish(HdmiResult("FAILED","Izin SYSTEM_ALERT_WINDOW belum aktif. Android dapat memblokir startActivity dari ForegroundService.",input.inputId,"TIF"))
  val uri=try{TvContract.buildChannelUriForPassthroughInput(input.inputId)}catch(e:Exception){return finish(HdmiResult("FAILED","Gagal membuat TIF URI: ${e.message}",input.inputId,"TIF",e.stackTraceToString()))}
  val intent=Intent(Intent.ACTION_VIEW,uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  return try {
   val resolved=appContext.packageManager.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)
   if(resolved==null)finish(HdmiResult("UNSUPPORTED","Tidak ada handler ACTION_VIEW untuk URI $uri (resolveActivity=null).",input.inputId,"TIF"))
   else {Log.i(TAG,"TIF URI=$uri resolved=${resolved.activityInfo?.packageName}/${resolved.activityInfo?.name}");appContext.startActivity(intent)
    finish(HdmiResult("OK","Intent TIF dikirim ke ${resolved.activityInfo?.packageName}. OS menerima startActivity; pastikan sumber TV benar-benar berubah.",input.inputId,"TIF"))}
  }catch(e:ActivityNotFoundException){finish(HdmiResult("UNSUPPORTED","ActivityNotFound untuk $uri: ${e.message}",input.inputId,"TIF",e.stackTraceToString()))}
   catch(e:SecurityException){finish(HdmiResult("FAILED","OS/firmware menolak TIF $uri: ${e.message}",input.inputId,"TIF",e.stackTraceToString()))}
   catch(e:Exception){finish(HdmiResult("FAILED","TIF gagal untuk $uri: ${e.message}",input.inputId,"TIF",e.stackTraceToString()))}
 }
 private fun launchOem(id:String,reason:String,background:Boolean,prior:String):HdmiResult {
  val pkg=fallbackPackage();val activity=fallbackActivity()
  if(pkg.isBlank())return finish(HdmiResult("UNSUPPORTED","$reason. Package Live TV/Source OEM belum diisi.",id,"OEM",prior))
  if(background&&Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(appContext))return finish(HdmiResult("FAILED","Izin SYSTEM_ALERT_WINDOW belum aktif; OS dapat memblokir intent OEM dari service.",id,"OEM",prior))
  return try {
   val intent=if(activity.isNotBlank()){val cls=if(activity.startsWith("."))pkg+activity else activity
    Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER); component = ComponentName(pkg, cls) }
   }else appContext.packageManager.getLaunchIntentForPackage(pkg)?:return finish(HdmiResult("UNSUPPORTED","Package $pkg tidak memiliki launcher Activity. Isi nama Activity OEM.",id,"OEM",prior))
   intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
   val resolved=appContext.packageManager.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)
   if(resolved==null)finish(HdmiResult("UNSUPPORTED","Tidak ada handler OEM untuk ${intent.component?:pkg}.",id,"OEM",prior))
   else {Log.i(TAG,"OEM intent=${intent.toUri(0)} reason=$reason");appContext.startActivity(intent)
    finish(HdmiResult("OK","Intent OEM dikirim ke ${intent.component?:pkg}. OS menerima startActivity; pilih HDMI bila belum otomatis.",id,"OEM",prior))}
  }catch(e:ActivityNotFoundException){finish(HdmiResult("UNSUPPORTED","Activity OEM tidak ditemukan: ${e.message}",id,"OEM",e.stackTraceToString()))}
   catch(e:SecurityException){finish(HdmiResult("FAILED","OS/firmware menolak intent OEM: ${e.message}",id,"OEM",e.stackTraceToString()))}
   catch(e:Exception){finish(HdmiResult("FAILED","Intent OEM gagal: ${e.message}",id,"OEM",e.stackTraceToString()))}
 }
 private fun finish(r:HdmiResult):HdmiResult {val log="STATUS=${r.status} | method=${r.methodUsed}\ninputId=${r.inputId}\n${r.message}"+if(r.exception.isBlank())"" else "\nEXCEPTION:\n${r.exception}"
  record(log);Log.i(TAG,log);return r}
 private fun record(s:String){prefs.edit().putString(KEY_LAST_LOG,s.takeLast(12000)).apply()}
 private fun portNumber(s:String)=Regex("(?i)HDMI\\s*[-_ ]?(\\d+)").find(s)?.groupValues?.getOrNull(1)?.toIntOrNull()?:0
 companion object {
  private const val TAG="ElvanoHDMI";private const val PREFS="elvano_hdmi";private const val KEY_LAST_LOG="last_diagnostic_log"
  const val KEY_AUTO_SWITCH="auto_switch";const val KEY_SELECTED_INPUT="selected_input";const val KEY_RETURN_STANDBY="return_standby"
  const val KEY_FALLBACK_PACKAGE="fallback_package";const val KEY_FALLBACK_ACTIVITY="fallback_activity"
 }
}
