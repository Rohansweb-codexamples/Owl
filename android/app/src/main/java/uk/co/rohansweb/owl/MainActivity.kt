package uk.co.rohansweb.owl
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.widget.*
import android.app.Activity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class MainActivity : Activity() {
 private val serviceId=UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
 private val writeId=UUID.fromString("0000ffe3-0000-1000-8000-00805f9b34fb")
 private val notifyId=UUID.fromString("0000ffe2-0000-1000-8000-00805f9b34fb")
 private val handler=Handler(Looper.getMainLooper())
 private var scanner:BluetoothLeScanner?=null
 private var gatt:BluetoothGatt?=null
 private var writeChar:BluetoothGattCharacteristic?=null
 private var speed=65
 private var distance=-1f
 private var connected=false
 private var scanning=false
 private var exploring=false
 private var turns=0
 private var nextId=1
 private lateinit var status:TextView
 private lateinit var distanceView:TextView
 private lateinit var detail:TextView
 private lateinit var connectButton:Button
 private lateinit var exploreButton:Button
 private lateinit var stopButton:Button
 private lateinit var speedLabel:TextView
 private val seen=mutableSetOf<String>()
 private val scanCallback=object:ScanCallback(){
  override fun onScanResult(type:Int,result:ScanResult){
   val d=result.device
   val name=try{d.name?:result.scanRecord?.deviceName?: ""}catch(_:SecurityException){""}
   if(name.isNotBlank()&&(name.contains("mbot",true)||name.contains("makeblock",true)||name.contains("mcore",true))&&seen.add(d.address)){
    stopScan(); connect(d)
   }
  }
  override fun onScanFailed(code:Int){runOnUiThread{status.text="Bluetooth scan failed ("+code+")"}}
 }
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=Color.rgb(10,48,35);window.navigationBarColor=Color.rgb(10,48,35);buildUi();updateUi()}
 private fun buildUi(){
  val root=LinearLayout(this).apply{orientation=1;setPadding(18,16,18,22);setBackgroundColor(Color.rgb(231,247,237))}
  val scroll=ScrollView(this);val page=LinearLayout(this).apply{orientation=1}
  page.addView(TextView(this).apply{text="OWL\nROBOT CONTROL";textSize=28f;setTextColor(Color.rgb(10,48,35));gravity=Gravity.CENTER;setPadding(8,12,8,16);setTypeface(null,1)})
  status=TextView(this).apply{text="Bluetooth not connected";textSize=16f;gravity=Gravity.CENTER;setTextColor(Color.DKGRAY);setPadding(8,12,8,12)}
  page.addView(status)
  connectButton=button("CONNECT TO mBOT"){connectFlow()};page.addView(connectButton,match())
  detail=TextView(this).apply{text="Tap Connect to request Android Nearby devices permission and scan for your robot.";textSize=13f;gravity=Gravity.CENTER;setTextColor(Color.DKGRAY);setPadding(8,8,8,14)};page.addView(detail)
  val sensor=card();sensor.addView(label("LIVE ULTRASONIC SENSOR"))
  distanceView=TextView(this).apply{text="— cm";textSize=38f;gravity=Gravity.CENTER;setTextColor(Color.rgb(20,116,74));setPadding(4,12,4,4);setTypeface(null,1)}
  sensor.addView(distanceView);sensor.addView(TextView(this).apply{text="Obstacle protection: stop below 12 cm";gravity=Gravity.CENTER;setTextColor(Color.DKGRAY);setPadding(4,4,4,10)})
  page.addView(sensor,match());page.addView(label("DRIVING CONTROLS"))
  val pad=LinearLayout(this).apply{orientation=1;gravity=Gravity.CENTER}
  pad.addView(controlRow(listOf("↖" to {drive(1,-1)},"FORWARD" to {drive(1,0)},"↗" to {drive(1,1)})))
  pad.addView(controlRow(listOf("LEFT" to {drive(0,-1)},"STOP" to {stopRobot()},"RIGHT" to {drive(0,1)})))
  pad.addView(controlRow(listOf("↙" to {drive(-1,-1)},"REVERSE" to {drive(-1,0)},"↘" to {drive(-1,1)})))
  page.addView(pad);page.addView(label("SPEED"))
  speedLabel=TextView(this).apply{text="65%";textSize=18f;gravity=Gravity.CENTER;setTextColor(Color.DKGRAY)};page.addView(speedLabel)
  page.addView(SeekBar(this).apply{max=100;progress=speed;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(b:SeekBar?,p:Int,user:Boolean){speed=p.coerceAtLeast(15);speedLabel.text=speed.toString()+"%"}
   override fun onStartTrackingTouch(b:SeekBar?){};override fun onStopTrackingTouch(b:SeekBar?){}
  })})
  stopButton=button("EMERGENCY STOP"){stopRobot()}.apply{setBackgroundColor(Color.rgb(180,35,25))};page.addView(stopButton,match())
  page.addView(label("AUTOMATION"));exploreButton=button("START EXPLORE MODE"){toggleExplore()};page.addView(exploreButton,match())
  page.addView(button("READ SENSOR NOW"){readDistance()},match())
  page.addView(button("DISCONNECT BLUETOOTH"){disconnect()},match())
  page.addView(TextView(this).apply{text="Features: BLE connection, live distance, obstacle stop, manual driving, speed control and cautious explore mode. Keep the robot in sight and use Emergency Stop if needed.";textSize=12f;setTextColor(Color.DKGRAY);setPadding(8,18,8,8)})
  scroll.addView(page);root.addView(scroll);setContentView(root)
 }
 private fun card()=LinearLayout(this).apply{orientation=1;setPadding(12,12,12,12);setBackgroundColor(Color.WHITE)}
 private fun label(t:String)=TextView(this).apply{text=t;textSize=15f;setTextColor(Color.rgb(20,116,74));setTypeface(null,1);setPadding(4,16,4,8)}
 private fun button(t:String,action:()->Unit)=Button(this).apply{text=t;textSize=14f;isAllCaps=false;setOnClickListener{action()};setTextColor(Color.WHITE);setBackgroundColor(Color.rgb(20,116,74))}
 private fun match()=LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=8}
 private fun controlRow(items:List<Pair<String,()->Unit>>)=LinearLayout(this).apply{
  gravity=Gravity.CENTER
  items.forEach{(name,action)->
   val b=button(name,action).apply{textSize=if(name.length>3)12f else 18f}
   addView(b,LinearLayout.LayoutParams(0,62,1f).apply{setMargins(3,3,3,3)})
   b.setOnTouchListener{_,e->when(e.action){MotionEvent.ACTION_DOWN->{action();true};MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{stopRobot();true};else->true}}
  }
 }
 private fun hasPermissions():Boolean{
  val wanted=if(Build.VERSION.SDK_INT>=31)arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT)else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
  val missing=wanted.filter{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
  if(missing.isNotEmpty()){requestPermissions(missing.toTypedArray(),41);return false};return true
 }
 override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){
  super.onRequestPermissionsResult(requestCode,permissions,grantResults)
  if(requestCode==41){if(hasPermissions()){detail.text="Permission granted. Starting scan…";connectFlow()}else{status.text="PERMISSION NEEDED";detail.text="Allow Nearby devices permission in Android Settings, then retry."}}
 }
 private fun connectFlow(){
  if(connected){disconnect();return};if(!hasPermissions()){detail.text="Android permission request opened. Choose Allow; the scan will start automatically.";return}
  val adapter=(getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
  if(adapter==null){status.text="Bluetooth is not supported on this device.";return}
  if(!adapter.isEnabled){status.text="Turn Bluetooth on to continue.";try{startActivityForResult(android.content.Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),42)}catch(_:Exception){};return}
  scanner=adapter.bluetoothLeScanner;seen.clear();status.text="SEARCHING FOR ROBOT";detail.text="Scanning for mBot / Makeblock. Keep the robot powered on.";scanning=true
  try{scanner?.startScan(scanCallback);handler.postDelayed({stopScan();if(!connected){status.text="ROBOT NOT FOUND";detail.text="No mBot found. Power it on, move closer and retry."}},15000)}catch(_:SecurityException){scanning=false;detail.text="Bluetooth permission was not granted."}
 }
 @SuppressLint("MissingPermission") private fun stopScan(){if(!scanning)return;try{scanner?.stopScan(scanCallback)}catch(_:Exception){};scanning=false}
 @SuppressLint("MissingPermission") private fun connect(device:BluetoothDevice){
  stopScan();runOnUiThread{status.text="Connecting to robot…"}
  gatt?.close()
  gatt=device.connectGatt(this,false,object:BluetoothGattCallback(){
   override fun onConnectionStateChange(g:BluetoothGatt,s:Int,state:Int){if(state==BluetoothProfile.STATE_CONNECTED)g.discoverServices()else if(state==BluetoothProfile.STATE_DISCONNECTED)runOnUiThread{connected=false;writeChar=null;status.text="Disconnected";updateUi()}}
   override fun onServicesDiscovered(g:BluetoothGatt,s:Int){
    val service=g.getService(serviceId);writeChar=service?.getCharacteristic(writeId)
    if(writeChar!=null){
     val n=service?.getCharacteristic(notifyId)
     if(n!=null){
      g.setCharacteristicNotification(n,true)
      val descriptor=n.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
      if(descriptor!=null){descriptor.value=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;g.writeDescriptor(descriptor)}
     }
     runOnUiThread{connected=true;status.text="Connected to mBot";detail.text="Ready. Sensor polling is active.";updateUi();readDistance();handler.post(sensorLoop)}
    }
    else runOnUiThread{status.text="mBot BLE service not found";detail.text="The device did not expose the expected mBot service."}
   }
   override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic){parseSensor(c.value)}
   @Deprecated("Legacy callback") override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray){parseSensor(value)}
  })
 }
 private val sensorLoop=object:Runnable{override fun run(){if(connected){readDistance();handler.postDelayed(this,500)}}}
 private fun parseSensor(data:ByteArray){
  if(data.size>=8&&data[0]==0xff.toByte()&&data[1]==0x55.toByte()){
   val v=ByteBuffer.wrap(data,4,4).order(ByteOrder.LITTLE_ENDIAN).float
   if(v.isFinite()&&v>=0&&v<500)runOnUiThread{distance=v;distanceView.text=String.format("%.1f cm",v);if(exploring)exploreStep()}
  }
 }
 private fun readDistance(){if(connected)send(byteArrayOf((nextId++ and 255).toByte(),1,1,3))}
 private fun packet(data:ByteArray)=byteArrayOf(0xff.toByte(),0x55,data.size.toByte())+data
 private fun send(data:ByteArray){val g=gatt?:return;val c=writeChar?:return;try{c.value=packet(data);c.writeType=BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;g.writeCharacteristic(c)}catch(_:Exception){status.text="Bluetooth write failed"}}
 private fun motors(left:Int,right:Int){
  fun motor(port:Int,value:Int):ByteArray{val v=value.coerceIn(-255,255);return byteArrayOf((nextId++ and 255).toByte(),2,10,port.toByte(),(v and 255).toByte(),((v shr 8)and 255).toByte())}
  send(motor(0,left));send(motor(1,right))
 }
 private fun drive(dir:Int,turn:Int){
  if(!connected){detail.text="Connect to the robot first.";return}
  if(distance in 0f..12f&&dir>0){stopRobot();status.text="OBSTACLE AHEAD — stopped";return}
  val p=speed;val l:Int;val r:Int
  when{dir==1&&turn==0->{l=-p;r=p};dir==-1&&turn==0->{l=p;r=-p};dir==0&&turn==-1->{l=-p/5;r=p};dir==0&&turn==1->{l=-p;r=p/5};dir==1&&turn==-1->{l=-p/3;r=p};dir==1&&turn==1->{l=-p;r=p/3};else->{l=p/2;r=-p/2}}
  motors(l,r)
 }
 private fun stopRobot(){motors(0,0);if(exploring){exploring=false;exploreButton.text="START EXPLORE MODE"}}
 private fun toggleExplore(){if(!connected){detail.text="Connect to the robot first.";return};exploring=!exploring;turns=0;exploreButton.text=if(exploring)"STOP EXPLORE MODE" else "START EXPLORE MODE";if(exploring)readDistance()else motors(0,0)}
 private fun exploreStep(){
  if(!exploring||distance<0)return
  if(distance>18f){turns=0;motors(-speed/2,speed/2)}
  else{motors(0,0);turns++;if(turns>8){exploring=false;exploreButton.text="START EXPLORE MODE";detail.text="No clear route detected. Robot stopped.";return};motors(-speed/2,-speed/2);handler.postDelayed({if(exploring)readDistance()},650)}
 }
 private fun updateUi(){connectButton.text=if(connected)"DISCONNECT ROBOT" else "CONNECT TO mBOT";exploreButton.isEnabled=connected;stopButton.isEnabled=connected}
 @SuppressLint("MissingPermission") private fun disconnect(){
  handler.removeCallbacks(sensorLoop);stopScan();try{gatt?.disconnect();gatt?.close()}catch(_:Exception){}
  gatt=null;writeChar=null;connected=false;exploring=false
  if(::status.isInitialized){status.text="Bluetooth not connected";detail.text="Ready to connect.";updateUi()}
 }
 override fun onDestroy(){disconnect();super.onDestroy()}
}