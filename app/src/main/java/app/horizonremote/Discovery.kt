package app.horizonremote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.Inet4Address
import kotlin.coroutines.resume

/**
 * Finds the bridge on the local network. The bridge advertises itself over mDNS as an
 * `_http._tcp` service named "Xgimi Bridge". Returns its IPv4 address, or null if nothing
 * turned up before the caller cancelled / timed out.
 */
class Discovery(private val context: Context) {

    suspend fun find(): String? = suspendCancellableCoroutine { cont ->
        val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val holder = arrayOfNulls<NsdManager.DiscoveryListener>(1)
        var finished = false

        fun finish(host: String?) {
            if (finished) return
            finished = true
            val active = holder[0]
            if (active != null) {
                try {
                    nsd.stopServiceDiscovery(active)
                } catch (e: Exception) {
                    // already stopped
                }
            }
            if (cont.isActive) cont.resume(host)
        }

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                finish(null)
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

            override fun onDiscoveryStarted(serviceType: String) {}

            override fun onDiscoveryStopped(serviceType: String) {}

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceName.contains("xgimi", ignoreCase = true)) return
                nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) {}

                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        val addr = resolved.host
                        if (addr is Inet4Address) finish(addr.hostAddress)
                    }
                })
            }
        }
        holder[0] = discoveryListener

        cont.invokeOnCancellation { finish(null) }
        try {
            nsd.discoverServices("_http._tcp.", NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            finish(null)
        }
    }
}
