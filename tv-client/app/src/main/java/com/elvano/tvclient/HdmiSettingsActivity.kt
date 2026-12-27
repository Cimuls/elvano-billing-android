package com.elvano.tvclient

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import com.elvano.tvclient.ui.ElvanoTheme
import com.elvano.tvclient.ui.TvFocusStyle

class HdmiSettingsActivity : Activity() {
 private lateinit var c:HdmiController
 private lateinit var auto:Switch
 private lateinit var standby:Switch
 private lateinit var spinner:Spinner
 private lateinit var pkg:EditText
 private lateinit var activityName:EditText
 private lateinit var status:TextView
 private lateinit var raw:LinearLayout
 private lateinit var packages:TextView
 private lateinit var activities:TextView
 private lateinit var log:TextView
 private var inputs:List<HdmiInput> = emptyList()
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState);c=HdmiController(this)
  val root=LinearLayout(this).apply{orientation=1;setPadding(dp(22),dp(20),dp(22),dp(24));setBackgroundColor(ElvanoTheme.BgPrimary)}
  root.addView(label("ELVANO • DIAGNOSTIK HDMI",22f,ElvanoTheme.ElectricBlueGlow))
  root.addView(label("KONFIGURASI INPUT"))
  auto=Switch(this).apply{text="Auto-switch HDMI saat sesi dimulai";setTextColor(Color.WHITE);isChecked=c.isAutoSwitchEnabled();TvFocusStyle.apply(this,this@HdmiSettingsActivity,ElvanoTheme.BgSecondary,8)};root.addView(auto,params(52))
  root.addView(label("INPUT HDMI TERPILIH"));spinner=Spinner(this).apply{TvFocusStyle.apply(this,this@HdmiSettingsActivity,ElvanoTheme.BgSecondary,8)};root.addView(spinner,params(52))
  root.addView(button("SCAN ULANG INPUT TV"){scan()},params(48))
  standby=Switch(this).apply{text="Kembali ke standby saat sesi dihentikan";setTextColor(Color.WHITE);isChecked=c.shouldReturnToStandby();TvFocusStyle.apply(this,this@HdmiSettingsActivity,ElvanoTheme.BgSecondary,8)};root.addView(standby,params(52))
  root.addView(label("OEM LIVE TV / SOURCE SWITCHER"))
  pkg=field("Package OEM, contoh: com.vendor.livetv",c.fallbackPackage());root.addView(pkg,params(50))
  activityName=field("Activity opsional, contoh: .MainActivity",c.fallbackActivity());root.addView(activityName,params(50))
  root.addView(button("SIMPAN PENGATURAN"){save();show("Pengaturan HDMI disimpan.")},params(48))
  root.addView(button("TES INTENT OEM (GLOBAL)"){save();val r=c.testOem(c.selectedInputId(),false);show(format(r));refreshLog()},params(48))
  root.addView(label("DIAGNOSTIK PERANGKAT",16f,ElvanoTheme.ElectricBlueGlow));status=body();root.addView(status)
  root.addView(button("REFRESH DIAGNOSTIK"){refresh()},params(48))
  root.addView(label("RAW TvInputManager.tvInputList"));raw=LinearLayout(this).apply{orientation=1};root.addView(raw)
  root.addView(label("PACKAGE LIVE TV / TvInput / SOURCE / HDMI"));packages=body();root.addView(packages)
  root.addView(label("ACTIVITY OEM TERDETEKSI • KOMPONEN YANG BISA DIBUKA"));activities=body().apply{setTextIsSelectable(true)};root.addView(activities)
  root.addView(label("LOG HDMI TERAKHIR • URI / INTENT / EXCEPTION",14f,Color.rgb(255,117,24)));log=body().apply{setTextIsSelectable(true)};root.addView(log)
  root.addView(button("KEMBALI"){finish()},params(50))
  setContentView(ScrollView(this).apply{isFillViewport=true;addView(root)})
  scan();refresh()
 }
 private fun scan(){
  inputs=c.discoverInputs()
  val labels=if(inputs.isEmpty())listOf("Tidak ada input HDMI/passthrough") else inputs.map{(if(it.portNumber>0)"HDMI ${it.portNumber}" else it.label)+" • ${it.label} • id=${it.inputId} • type=${it.type} • passthrough=${it.passthrough}"}
  spinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_item,labels).apply{setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)}
  val index=inputs.indexOfFirst{it.inputId==c.selectedInputId()};if(index>=0)spinner.setSelection(index)
 }
 private fun refresh(){
  val d=c.diagnostics()
  status.text="Model: ${d.model}\nManufacturer: ${d.manufacturer}\nAndroid: ${d.androidVersion} (SDK ${d.sdk})\nSYSTEM_ALERT_WINDOW: ${if(d.overlayGranted)"AKTIF" else "TIDAK AKTIF"}\nForegroundService billing: ${if(d.foregroundServiceActive)"AKTIF" else "TIDAK AKTIF"}"
  raw.removeAllViews()
  if(d.rawInputs.isEmpty())raw.addView(body().apply{text="tvInputList KOSONG"})
  d.rawInputs.forEachIndexed{n,i->
   val card=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(8),dp(10),dp(8));background=panel();isFocusable=false}
   card.addView(body().apply{text="#${n+1} ${i.label}\ninputId: ${i.inputId}\ntype: ${i.type} • isPassthroughInput: ${i.passthrough}"})
   val row=LinearLayout(this).apply{orientation=0}
   row.addView(button("TES TIF"){val r=c.testTif(i.inputId,false);show(format(r));refreshLog()},LinearLayout.LayoutParams(0,dp(46),1f))
   row.addView(button("TES INTENT OEM"){save();val r=c.testOem(i.inputId,false);show(format(r));refreshLog()},LinearLayout.LayoutParams(0,dp(46),1f))
   card.addView(row);raw.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
  }
  packages.text=if(d.candidatePackages.isEmpty())"Tidak ada package kandidat terlihat. Package visibility Android 11+ dapat membatasi daftar." else d.candidatePackages.joinToString("\n")
  activities.text=if(d.candidateActivities.isEmpty())"Tidak ditemukan Activity OEM yang exported." else d.candidateActivities.joinToString("\n")
  refreshLog()
 }
 private fun refreshLog(){log.text=c.lastDiagnosticLog()}
 private fun format(r:HdmiResult)="STATUS: ${r.status}\nMETHOD: ${r.methodUsed}\nINPUT ID: ${r.inputId}\n${r.message}"+if(r.exception.isBlank())"" else "\nEXCEPTION:\n${r.exception}"
 private fun show(s:String){status.text=s}
 private fun save(){c.saveSettings(auto.isChecked,inputs.getOrNull(spinner.selectedItemPosition)?.inputId.orEmpty(),standby.isChecked,pkg.text.toString(),activityName.text.toString())}
 private fun field(h:String,v:String)=EditText(this).apply{hint=h;setText(v);setTextColor(Color.WHITE);setHintTextColor(0xFF8794A8.toInt());isSingleLine=true;TvFocusStyle.apply(this,this@HdmiSettingsActivity,ElvanoTheme.BgSecondary,8);setPadding(dp(12),dp(7),dp(12),dp(7))}
 private fun label(s:String,size:Float=12f,color:Int=ElvanoTheme.TextSecondary)=TextView(this).apply{text=s;textSize=size;typeface=Typeface.DEFAULT_BOLD;setTextColor(color);setPadding(0,dp(12),0,dp(7))}
 private fun body()=TextView(this).apply{textSize=12f;setTextColor(Color.WHITE);setPadding(dp(10),dp(8),dp(10),dp(8));background=panel();typeface=Typeface.MONOSPACE;isFocusable=true}
 private fun button(s:String,action:()->Unit)=Button(this).apply{text=s;textSize=11f;isAllCaps=false;typeface=Typeface.DEFAULT_BOLD;setTextColor(Color.WHITE);TvFocusStyle.apply(this,this@HdmiSettingsActivity,ElvanoTheme.BgSecondary,8);setOnClickListener{action()}}
 private fun params(h:Int)=LinearLayout.LayoutParams(-1,dp(h)).apply{bottomMargin=dp(7)}
 private fun panel()=GradientDrawable().apply{setColor(ElvanoTheme.BgSecondary);setStroke(dp(1),0xFF34445A.toInt());cornerRadius=dp(8).toFloat()}
 private fun fieldBg()=GradientDrawable().apply{setColor(ElvanoTheme.BgSecondary);setStroke(dp(1),ElvanoTheme.ElectricBlue);cornerRadius=dp(8).toFloat()}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}
