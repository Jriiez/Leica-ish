package id.jristudio.leicaish

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock

/** Foreground only. Discard stale fixes and forget coordinates on pause or opt-out. */
internal class LocationSource(private val app:Context):LocationListener {
    private val manager by lazy { app.getSystemService(LocationManager::class.java) }
    private var value:Location?=null
    private var active=false
    fun permitted()=app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED
    override fun onLocationChanged(location:Location) {
        if(active && location.elapsedRealtimeNanos >= (value?.elapsedRealtimeNanos ?: 0L)) value=Location(location)
    }
    fun current()=value?.takeIf { active && permitted() &&
        SystemClock.elapsedRealtimeNanos()-it.elapsedRealtimeNanos in 0L..120_000_000_000L }?.let(::Location)
    @SuppressLint("MissingPermission")
    fun listen(enable:Boolean) {
        if (active) runCatching { manager?.removeUpdates(this) }
        value=null
        active=enable && permitted()
        if (!active) return
        val services=manager ?: return
        val fine=app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
        listOf(LocationManager.NETWORK_PROVIDER,LocationManager.GPS_PROVIDER).forEach { provider ->
            if (fine || provider!=LocationManager.GPS_PROVIDER) runCatching {
                if(services.isProviderEnabled(provider)){
                    services.getLastKnownLocation(provider)?.let(::onLocationChanged)
                    services.requestLocationUpdates(provider,15000,10f,this,Looper.getMainLooper())
                }
            }
        }
    }
}
