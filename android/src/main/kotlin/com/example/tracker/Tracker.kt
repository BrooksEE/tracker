package com.example.tracker
import android.content.Intent
import android.content.pm.ServiceInfo
import android.app.PendingIntent
import android.app.Service
import android.os.Looper
import android.os.Handler
import android.os.Message
import android.os.HandlerThread
import android.os.Process
import android.widget.Toast
import android.os.IBinder
import android.util.Log
import android.app.Notification
import android.app.NotificationChannel
import android.app.Notification.Builder
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import android.app.Activity
import android.content.Context
import android.os.Build
import android.app.NotificationManager
import android.graphics.Color
import android.os.Bundle
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
import io.flutter.embedding.android.FlutterActivity

import android.content.Context.NOTIFICATION_SERVICE
import android.app.ActivityManager
import android.os.Binder
import android.location.Location
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.OnCompleteListener
import com.google.android.gms.tasks.Task
import java.util.HashMap

import android.R.attr.data

import org.json.JSONObject
import android.os.PowerManager
import android.provider.Settings
import android.net.Uri



public class Tracker : Service() {
    private var data: Messenger? = null
    private var mFusedLocationClient: FusedLocationProviderClient? = null
    private var mLocationCallback: LocationCallback? = null

    fun onNewLocation(loc: Location) {
        val msg: Message = Message.obtain()
        val bundle = Bundle()
        val map: JSONObject = JSONObject()
        map.put("lat", loc.getLatitude())
        map.put("lon", loc.getLongitude())
        map.put("ele", loc.getAltitude())
        map.put("acc", loc.getAccuracy())
        map.put("epoch", loc.getTime())
        bundle.putString("loc", map.toString())
        msg.setData(bundle)
        try {
            data?.send(msg)
        } catch (e: RemoteException) {
            Log.e("LOC", e.toString())
        }
    }

    override fun onCreate() {
        Log.i("LOC", "onCreate()")
        super.onCreate()

        mFusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        mLocationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                super.onLocationResult(locationResult)
                //Log.i("LOC", locationResult.toString())
                locationResult.getLastLocation()?.let { onNewLocation(it) }
            }
        }
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000)
                .setMinUpdateIntervalMillis(500)
                .build()

        try {
            mFusedLocationClient?.getLastLocation()
                    ?.addOnCompleteListener(object : OnCompleteListener<Location?> {
                        override fun onComplete(task: Task<Location?>) {
                            if (task.isSuccessful() && task.getResult() != null) {
                                //var loc : Location = task.getResult()
                                //onNewLocation(loc)
                                mFusedLocationClient?.requestLocationUpdates(
                                        locationRequest,
                                        mLocationCallback!!,
                                        Looper.getMainLooper())

                            } else {
                                Log.w("LOC", "Failed to get location.")
                            }
                        }
                    })
        } catch (unlikely: SecurityException) {
            Log.e("LOC", "Lost location permission.$unlikely")
        }

    }

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        Log.i("BLE", "onStartCommand")
        intent.getStringExtra("title")?.let { ProgressSession.plainTitle = it }
        intent.getStringExtra("text")?.let { ProgressSession.plainText = it }
        ProgressNotification.ensureChannel(this)

        // startForeground first: Android allows only a few seconds after
        // startForegroundService, and the main thread may already be slow.
        // The race-progress bar if a session is already showing it (the plugin
        // may have posted it before this ran), otherwise the plain notification.
        try {
            startForeground(
                ProgressNotification.ONGOING_ID,
                ProgressNotification.buildOngoing(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } catch (e: Exception) {
            // Location permission missing, or a while-in-use location service
            // started from the background: Android refuses with a
            // SecurityException. Stop instead of crashing the app.
            Log.w("LOC", "Could not start location tracking", e)
            stopSelf()
            return START_NOT_STICKY
        }
        ProgressSession.serviceRunning = true

        data = intent.getParcelableExtra("messenger")
        Toast.makeText(this, "Location Tracking Starting", Toast.LENGTH_SHORT).show()

        // 🔋 Check / request battery optimization exemption
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            val batteryIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(batteryIntent)
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent): IBinder? {
        // We don't provide binding, so return null
        return null
    }

    override fun onDestroy() {
        ProgressSession.serviceRunning = false
        mLocationCallback?.let { mFusedLocationClient?.removeLocationUpdates(it) }
        Toast.makeText(this, "service done", Toast.LENGTH_SHORT).show()
//        if(result != null) {
//            scanner?.stopScan(result)
//        }
        super.onDestroy()
    }

}

