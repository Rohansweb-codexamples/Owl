package uk.co.rohansweb.owl

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.net.Uri
import android.os.Environment
import android.content.BroadcastReceiver
import android.content.IntentFilter
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.io.FileOutputStream
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class MainActivity : Activity() {
    private val serviceId = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
    private val writeId = UUID.fromString("0000ffe3-0000-1000-8000-00805f9b34fb")
    private val notifyId = UUID.fromString("0000ffe2-0000-1000-8000-00805f9b34fb")
    private val cccId = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val handler = Handler(Looper.getMainLooper())
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var speed = 65
    private var distance = -1f
    private var connected = false
    private var scanning = false
    private var exploring = false
    private var alarmActive = false
    private var nextId = 1
    private var turns = 0
    private var phoneMode = false
    private var themeChoice = 0
    private var obstacleLimit = 12
    private var alertsEnabled = true
    private var updateInProgress = false
    private var tone: ToneGenerator? = null
    private lateinit var status: TextView
    private lateinit var distanceView: TextView
    private lateinit var obstacleView: TextView
    private lateinit var sensorBar: ProgressBar
    private lateinit var detail: TextView
    private lateinit var connectButton: Button
    private lateinit var exploreButton: Button
    private lateinit var stopButton: Button
    private lateinit var speedLabel: TextView
    private val seen = mutableSetOf<String>()
    private val discovered = linkedMapOf<String, BluetoothDevice>()
    private val deviceNames = linkedMapOf<String, String>()

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            val name = try { d.name ?: result.scanRecord?.deviceName ?: "" } catch (_: SecurityException) { "" }
            discovered[d.address] = d
            deviceNames[d.address] = if (name.isBlank()) "Unnamed Bluetooth device" else name
            if (seen.add(d.address)) {
                runOnUiThread { detail.text = "Found " + discovered.size + " Bluetooth device(s). Keep scanning…" }
            }
        }
        override fun onScanFailed(code: Int) {
            runOnUiThread { status.text = "SCAN FAILED  •  $code"; detail.text = "Check Bluetooth permission and try again." }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 13, 19)
        window.navigationBarColor = Color.rgb(8, 13, 19)
        window.decorView.systemUiVisibility = 0
        tone = ToneGenerator(AudioManager.STREAM_ALARM, 85)
        val prefs = getSharedPreferences("owl", MODE_PRIVATE)
        phoneMode = prefs.getBoolean("phone_mode", false)
        themeChoice = prefs.getInt("theme", 0).coerceIn(0, 3)
        obstacleLimit = prefs.getInt("obstacle_limit", 12).coerceIn(3, 50)
        alertsEnabled = prefs.getBoolean("alerts_enabled", true)
        applyPhoneMode()
        buildUi()
        refreshUi()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 20, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun buildUi() {
        val palettes = arrayOf(
            intArrayOf(Color.rgb(7, 13, 24), Color.rgb(15, 28, 48), Color.rgb(28, 42, 61), Color.rgb(73, 151, 255)),
            intArrayOf(Color.rgb(8, 13, 19), Color.rgb(16, 31, 43), Color.rgb(27, 45, 59), Color.rgb(42, 220, 133)),
            intArrayOf(Color.rgb(25, 10, 24), Color.rgb(48, 20, 44), Color.rgb(65, 31, 56), Color.rgb(255, 117, 91)),
            intArrayOf(Color.rgb(16, 10, 31), Color.rgb(33, 22, 59), Color.rgb(48, 35, 77), Color.rgb(180, 130, 255))
        )
        val palette = palettes[themeChoice]
        val bg = palette[0]
        val panel = palette[2]
        val green = palette[3]
        val muted = Color.rgb(169, 184, 202)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(palette[0], palette[1], palette[0]))
            setPadding(dp(18), dp(18), dp(18), dp(22))
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        brand.addView(text("OWL", 30f, Color.WHITE, true))
        brand.addView(text("ROBOT CONTROL SYSTEM", 10f, muted, true))
        top.addView(brand)
        val settings = TextView(this).apply {
            text = "⚙"; textSize = 27f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = rounded(panel, 30); setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { showSettings() }
        }
        top.addView(settings, LinearLayout.LayoutParams(dp(48), dp(44)).apply { rightMargin = dp(8) })
        val live = TextView(this).apply {
            text = "● OFFLINE"; textSize = 11f; setTextColor(muted); gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9)); background = rounded(panel, 30)
        }
        status = live
        top.addView(live)
        page.addView(top, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })

        val sensorCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(16))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(palette[2], palette[1])).apply { cornerRadius = dp(28).toFloat(); setStroke(dp(1), Color.argb(95, Color.red(green), Color.green(green), Color.blue(green))) }
        }
        val sensorHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sensorHead.addView(text("LIVE TRACKING", 13f, muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        sensorHead.addView(text("ULTRASONIC  /  FRONT", 9f, muted, true))
        sensorCard.addView(sensorHead)
        distanceView = text("—", 58f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        sensorCard.addView(distanceView)
        sensorCard.addView(text("CENTIMETRES", 10f, muted, true).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(12)) })
        sensorBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0; progressTintList = android.content.res.ColorStateList.valueOf(green)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(48, 62, 72))
        }
        sensorCard.addView(sensorBar, LinearLayout.LayoutParams(-1, dp(7)))
        obstacleView = text("WAITING FOR SENSOR DATA", 12f, muted, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(2))
        }
        sensorCard.addView(obstacleView)
        page.addView(sensorCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })

        page.addView(text("ROBOT CONNECTION", 11f, muted, true).apply { setPadding(dp(2), dp(2), 0, dp(8)) })
        connectButton = Button(this).apply {
            text = "SCAN FOR DEVICES"; isAllCaps = false; textSize = 14f
            setTextColor(Color.rgb(5, 22, 15)); background = rounded(green, 16)
            setOnClickListener { connectFlow() }
        }
        page.addView(connectButton, LinearLayout.LayoutParams(-1, dp(54)).apply { bottomMargin = dp(5) })
        detail = text("Scan for nearby Bluetooth devices, then tap your robot in the list.", 11f, muted).apply {
            gravity = Gravity.CENTER; setPadding(dp(8), dp(5), dp(8), dp(14))
        }
        page.addView(detail)

        page.addView(text("REMOTE CONTROL", 11f, muted, true).apply { setPadding(dp(2), dp(8), 0, dp(10)) })
        val pad = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        pad.addView(controlRow(listOf("↖" to { drive(1, -1) }, "↑" to { drive(1, 0) }, "↗" to { drive(1, 1) }), true))
        pad.addView(controlRow(listOf("←" to { drive(0, -1) }, "■" to { stopRobot() }, "→" to { drive(0, 1) }), false))
        pad.addView(controlRow(listOf("↙" to { drive(-1, -1) }, "↓" to { drive(-1, 0) }, "↘" to { drive(-1, 1) }), true))
        page.addView(pad, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val speedPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12)); background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(palette[2], palette[1])).apply { cornerRadius = dp(24).toFloat() }
        }
        val speedRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        speedRow.addView(text("MOTOR SPEED", 11f, muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        speedLabel = text("65%", 16f, green, true); speedRow.addView(speedLabel)
        speedPanel.addView(speedRow)
        speedPanel.addView(SeekBar(this).apply {
            max = 100; progress = speed; progressTintList = android.content.res.ColorStateList.valueOf(green)
            thumbTintList = android.content.res.ColorStateList.valueOf(green)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    speed = value.coerceAtLeast(15); speedLabel.text = "$speed%"
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
        page.addView(speedPanel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        stopButton = Button(this).apply {
            text = "EMERGENCY STOP"; isAllCaps = false; textSize = 14f
            setTextColor(Color.WHITE); background = rounded(Color.rgb(190, 48, 58), 16)
            setOnClickListener { stopRobot() }
        }
        page.addView(stopButton, LinearLayout.LayoutParams(-1, dp(54)).apply { bottomMargin = dp(10) })
        exploreButton = Button(this).apply {
            text = "START EXPLORE MODE"; isAllCaps = false; textSize = 14f
            setTextColor(green); background = rounded(Color.rgb(18, 49, 39), 16)
            setOnClickListener { toggleExplore() }
        }
        page.addView(exploreButton, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(10) })
        page.addView(Button(this).apply {
            text = "DISCONNECT"; isAllCaps = false; setTextColor(muted); background = rounded(panel, 16)
            setOnClickListener { disconnect() }
        }, LinearLayout.LayoutParams(-1, dp(48)))
        page.addView(text("Obstacle alert threshold: $obstacleLimit cm. Keep the robot in sight. Tracking stays visible while you drive.", 10f, muted).apply {
            gravity = Gravity.CENTER; setPadding(dp(10), dp(16), dp(10), dp(6))
        })
        scroll.addView(page)
        val contentWidth = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt().let { (it - 36).coerceAtMost(820) }
        root.addView(scroll, LinearLayout.LayoutParams(dp(contentWidth), -1))
        setContentView(root)
    }

    private fun controlRow(items: List<Pair<String, () -> Unit>>, directional: Boolean): LinearLayout {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        items.forEach { (symbol, action) ->
            val b = TextView(this).apply {
                text = symbol; textSize = if (symbol == "■") 22f else 27f
                setTextColor(if (symbol == "■") Color.WHITE else Color.rgb(221, 238, 230))
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (symbol == "■") Color.rgb(190, 48, 58) else Color.rgb(29, 43, 54))
                    setStroke(dp(1), if (directional) Color.rgb(58, 79, 91) else Color.rgb(42, 220, 133))
                }
            }
            row.addView(b, LinearLayout.LayoutParams(dp(if (phoneMode) 70 else 78), dp(if (phoneMode) 70 else 78)).apply { setMargins(dp(7), dp(5), dp(7), dp(5)) })
            b.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> { action(); true }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { stopRobot(); true }
                    else -> true
                }
            }
        }
        return row
    }

    private fun hasPermissions(): Boolean {
        val wanted = if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 41); return false }
        return true
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == 41) {
            if (hasPermissions()) { detail.text = "Permission granted. Searching…"; connectFlow() }
            else { detail.text = "Nearby devices permission is required to connect."; status.text = "● PERMISSION NEEDED" }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectFlow() {
        if (connected) { disconnect(); return }
        if (!hasPermissions()) { detail.text = "Allow Nearby devices. Scanning starts automatically."; return }
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null) { detail.text = "Bluetooth is not supported on this device."; return }
        if (!adapter.isEnabled) {
            status.text = "● BLUETOOTH OFF"
            try { startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 42) } catch (_: Exception) {}
            return
        }
        scanner = adapter.bluetoothLeScanner
        seen.clear(); discovered.clear(); deviceNames.clear(); scanning = true
        status.text = "● SEARCHING"; detail.text = "Searching for nearby Bluetooth devices…"
        try {
            scanner?.startScan(scanCallback)
            handler.postDelayed({
                stopScan()
                if (!connected) {
                    status.text = if (discovered.isEmpty()) "● NOT FOUND" else "● CHOOSE DEVICE"
                    if (discovered.isEmpty()) detail.text = "No Bluetooth devices found. Turn the robot on, move closer and retry."
                    else showDevicePicker()
                }
            }, 12000)
        } catch (_: SecurityException) { scanning = false; detail.text = "Bluetooth permission was denied." }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK) connectFlow()
    }

    @SuppressLint("MissingPermission")
    private fun showDevicePicker() {
        if (discovered.isEmpty()) return
        val devices = discovered.values.toList()
        val labels = devices.map { device ->
            val name = deviceNames[device.address] ?: "Bluetooth device"
            "${name}\n${device.address}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("BLUETOOTH DEVICES  •  ${devices.size} FOUND")
            .setMessage("Tap the device you want OWL to connect to.")
            .setItems(labels) { _, which ->
                detail.text = "Connecting to " + (deviceNames[devices[which].address] ?: "selected device") + "…"
                connect(devices[which])
            }
            .setNegativeButton("CANCEL") { _, _ ->
                status.text = "● OFFLINE"
                detail.text = "No device selected. Tap connect to scan again."
            }
            .setNeutralButton("SCAN AGAIN") { _, _ -> connectFlow() }
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        if (!scanning) return
        try { scanner?.stopScan(scanCallback) } catch (_: Exception) {}
        scanning = false
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice) {
        stopScan(); runOnUiThread { status.text = "● CONNECTING" }
        try { gatt?.close() } catch (_: Exception) {}
        gatt = device.connectGatt(this, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, state: Int) {
                if (state == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
                else if (state == BluetoothProfile.STATE_DISCONNECTED) runOnUiThread {
                    connected = false; writeChar = null; stopAlarm(); status.text = "● DISCONNECTED"; refreshUi()
                }
            }
            override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
                val service = g.getService(serviceId)
                writeChar = service?.getCharacteristic(writeId)
                val notify = service?.getCharacteristic(notifyId)
                if (writeChar != null) {
                    if (notify != null) {
                        g.setCharacteristicNotification(notify, true)
                        val descriptor = notify.getDescriptor(cccId)
                        if (descriptor != null) {
                            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            g.writeDescriptor(descriptor)
                        }
                    }
                    runOnUiThread {
                        connected = true; status.text = "● CONNECTED"; detail.text = "Robot connected. Live sensor polling started."
                        refreshUi(); readDistance(); handler.removeCallbacks(sensorLoop); handler.post(sensorLoop)
                    }
                } else runOnUiThread {
                    status.text = "● SERVICE NOT FOUND"
                    detail.text = "The device did not expose the expected mBot BLE service."
                }
            }
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { parseSensor(c.value) }
            @Deprecated("Legacy callback")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { parseSensor(value) }
        })
    }

    private val sensorLoop = object : Runnable {
        override fun run() {
            if (connected) { readDistance(); handler.postDelayed(this, 350) }
        }
    }

    private fun parseSensor(data: ByteArray) {
        if (data.size >= 8 && data[0] == 0xff.toByte() && data[1] == 0x55.toByte()) {
            val value = ByteBuffer.wrap(data, 4, 4).order(ByteOrder.LITTLE_ENDIAN).float
            if (value.isFinite() && value >= 0f && value < 500f) runOnUiThread {
                distance = value
                distanceView.text = String.format("%.1f", value)
                sensorBar.progress = (value.coerceIn(0f, 100f)).toInt()
                if (value <= obstacleLimit.toFloat()) {
                    obstacleView.text = "OBSTACLE AHEAD  •  ALARM ACTIVE"
                    obstacleView.setTextColor(Color.rgb(255, 92, 98))
                    startAlarm()
                    if (exploring) { motors(0, 0); exploreTurn() }
                } else {
                    obstacleView.text = "PATH CLEAR  •  TRACKING LIVE"
                    obstacleView.setTextColor(Color.rgb(42, 220, 133))
                    stopAlarm()
                    if (exploring) exploreStep()
                }
            }
        }
    }

    private fun startAlarm() {
        if (!alertsEnabled || alarmActive) return
        alarmActive = true
        try { tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700) } catch (_: Exception) {}
        handler.postDelayed(alarmLoop, 1000)
    }
    private val alarmLoop = object : Runnable {
        override fun run() {
            if (alarmActive) {
                try { tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700) } catch (_: Exception) {}
                handler.postDelayed(this, 1000)
            }
        }
    }
    private fun stopAlarm() {
        alarmActive = false; handler.removeCallbacks(alarmLoop)
        try { tone?.stopTone() } catch (_: Exception) {}
    }

    private fun readDistance() {
        if (connected) send(byteArrayOf((nextId++ and 255).toByte(), 1, 1, 3))
    }
    private fun packet(data: ByteArray) = byteArrayOf(0xff.toByte(), 0x55, data.size.toByte()) + data
    private fun send(data: ByteArray) {
        val g = gatt ?: return
        val c = writeChar ?: return
        try {
            c.value = packet(data); c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            g.writeCharacteristic(c)
        } catch (_: Exception) { runOnUiThread { detail.text = "Bluetooth command could not be sent." } }
    }
    private fun motors(left: Int, right: Int) {
        fun motor(port: Int, value: Int): ByteArray {
            val v = value.coerceIn(-255, 255)
            return byteArrayOf((nextId++ and 255).toByte(), 2, 10, port.toByte(), (v and 255).toByte(), ((v shr 8) and 255).toByte())
        }
        send(motor(0, left)); send(motor(1, right))
    }
    private fun drive(dir: Int, turn: Int) {
        if (!connected) { detail.text = "Connect to the robot first."; return }
        if (distance in 0f..obstacleLimit.toFloat() && dir > 0) { motors(0, 0); detail.text = "Obstacle ahead. Forward movement blocked."; return }
        val p = speed
        val pair = when {
            dir == 1 && turn == 0 -> -p to p
            dir == -1 && turn == 0 -> p to -p
            dir == 0 && turn == -1 -> -p / 5 to p
            dir == 0 && turn == 1 -> -p to p / 5
            dir == 1 && turn == -1 -> -p / 3 to p
            dir == 1 && turn == 1 -> -p to p / 3
            else -> p / 2 to -p / 2
        }
        motors(pair.first, pair.second)
    }
    private fun stopRobot() {
        if (connected) motors(0, 0)
        if (exploring) { exploring = false; exploreButton.text = "START EXPLORE MODE" }
    }
    private fun toggleExplore() {
        if (!connected) { detail.text = "Connect to the robot first."; return }
        exploring = !exploring; turns = 0
        exploreButton.text = if (exploring) "STOP EXPLORE MODE" else "START EXPLORE MODE"
        if (exploring) readDistance() else motors(0, 0)
    }
    private fun exploreStep() {
        if (!exploring || distance < 0f) return
        if (distance > 18f) motors(-speed / 2, speed / 2) else { motors(0, 0); exploreTurn() }
    }
    private fun exploreTurn() {
        if (!exploring) return
        turns++
        if (turns >= 5) {
            exploring = false; motors(0, 0); exploreButton.text = "START EXPLORE MODE"
            detail.text = "Explore paused. Check the route and restart."
        } else {
            motors(-speed / 2, -speed / 2)
            handler.postDelayed({ if (exploring) readDistance() }, 650)
        }
    }

    private fun applyPhoneMode() {
        requestedOrientation = if (phoneMode) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun showSettings() {
        val prefs = getSharedPreferences("owl", MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(8))
        }
        val phoneSwitch = Switch(this).apply {
            text = "Phone layout"
            setTextColor(Color.WHITE)
            isChecked = phoneMode
        }
        layout.addView(phoneSwitch)
        phoneSwitch.setOnCheckedChangeListener { _, checked ->
            phoneMode = checked
            prefs.edit().putBoolean("phone_mode", checked).apply()
            applyPhoneMode()
            buildUi()
            refreshUi()
        }
        layout.addView(text("APP THEME", 12f, Color.LTGRAY, true).apply { setPadding(0, dp(18), 0, dp(7)) })
        val themeNames = arrayOf("Android 13 · Ocean", "Emerald", "Sunset", "Violet")
        val themeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, themeNames)
            setSelection(themeChoice)
        }
        layout.addView(themeSpinner)
        themeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != themeChoice) {
                    themeChoice = position
                    prefs.edit().putInt("theme", position).apply()
                    buildUi()
                    refreshUi()
                }
            }
        }
        layout.addView(text("OBSTACLE ALERT DISTANCE · $obstacleLimit CM", 12f, Color.LTGRAY, true).apply { setPadding(0, dp(18), 0, 0) })
        val threshold = SeekBar(this).apply {
            max = 47
            progress = obstacleLimit - 3
        }
        layout.addView(threshold)
        threshold.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                obstacleLimit = value + 3
                (layout.getChildAt(3) as TextView).text = "OBSTACLE ALERT DISTANCE · $obstacleLimit CM"
                prefs.edit().putInt("obstacle_limit", obstacleLimit).apply()
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        val alertSwitch = Switch(this).apply {
            text = "Sound obstacle alerts"
            setTextColor(Color.WHITE)
            isChecked = alertsEnabled
        }
        layout.addView(alertSwitch)
        alertSwitch.setOnCheckedChangeListener { _, checked ->
            alertsEnabled = checked
            prefs.edit().putBoolean("alerts_enabled", checked).apply()
            if (!checked) stopAlarm()
        }
        layout.addView(text("Updates install over your current OWL app and keep its saved settings.", 11f, Color.LTGRAY).apply { setPadding(0, dp(16), 0, 0) })
        AlertDialog.Builder(this)
            .setTitle("OWL SETTINGS")
            .setView(ScrollView(this).apply { addView(layout) })
            .setPositiveButton("CHECK FOR UPDATES") { _, _ -> checkForUpdates() }
            .setNegativeButton("DONE", null)
            .show()
    }

    private fun checkForUpdates() {
        if (updateInProgress) return
        updateInProgress = true
        Toast.makeText(this, "Checking for OWL updates…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val connection = (URL("https://api.github.com/repos/Rohansweb-codexamples/Owl/releases/tags/owl-android-latest").openConnection() as HttpURLConnection)
                connection.connectTimeout = 12000
                connection.readTimeout = 12000
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("User-Agent", "OWL-Android-App")
                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                connection.disconnect()
                val assets = json.getJSONArray("assets")
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name").endsWith(".apk", true)) {
                        apkUrl = asset.optString("browser_download_url")
                        break
                    }
                }
                if (apkUrl.isNullOrBlank()) throw Exception("No APK is attached to the latest release.")
                val target = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "owl-update.apk")
                target.parentFile?.mkdirs()
                val download = (URL(apkUrl).openConnection() as HttpURLConnection)
                download.connectTimeout = 15000
                download.readTimeout = 30000
                download.setRequestProperty("User-Agent", "OWL-Android-App")
                download.inputStream.use { input -> FileOutputStream(target).use { output -> input.copyTo(output) } }
                download.disconnect()
                runOnUiThread {
                    updateInProgress = false
                    AlertDialog.Builder(this)
                        .setTitle("Update downloaded")
                        .setMessage("The latest OWL APK is ready. Android will ask you to approve installing the update.")
                        .setPositiveButton("INSTALL") { _, _ -> installUpdate(target) }
                        .setNegativeButton("LATER", null)
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    updateInProgress = false
                    AlertDialog.Builder(this).setTitle("Update check failed")
                        .setMessage(error.message ?: "Could not check for updates. Check your internet connection.")
                        .setPositiveButton("OK", null).show()
                }
            }
        }.start()
    }

    private fun installUpdate(file: File) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName"))
                startActivity(intent)
                Toast.makeText(this, "Allow OWL to install updates, then press Settings → Check for updates again.", Toast.LENGTH_LONG).show()
                return
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = uri
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            startActivity(intent)
        } catch (error: Exception) {
            AlertDialog.Builder(this).setTitle("Cannot start installer")
                .setMessage(error.message ?: "Android could not open the package installer.")
                .setPositiveButton("OK", null).show()
        }
    }

    private fun refreshUi() {
        if (::connectButton.isInitialized) connectButton.text = if (connected) "DISCONNECT ROBOT" else "SCAN FOR DEVICES"
        if (::exploreButton.isInitialized) exploreButton.isEnabled = connected
        if (::stopButton.isInitialized) stopButton.isEnabled = connected
    }
    @SuppressLint("MissingPermission")
    private fun disconnect() {
        handler.removeCallbacks(sensorLoop); stopScan(); stopAlarm()
        try { gatt?.disconnect(); gatt?.close() } catch (_: Exception) {}
        gatt = null; writeChar = null; connected = false; exploring = false
        if (::status.isInitialized) {
            status.text = "● OFFLINE"; detail.text = "Tap scan to show all nearby Bluetooth devices."
            distanceView.text = "—"; obstacleView.text = "WAITING FOR SENSOR DATA"
            obstacleView.setTextColor(Color.rgb(148, 164, 177)); sensorBar.progress = 0
            exploreButton.text = "START EXPLORE MODE"; refreshUi()
        }
    }
    override fun onDestroy() {
        disconnect()
        try { tone?.release() } catch (_: Exception) {}
        super.onDestroy()
    }
}