/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.pir.internal.settings

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Process
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.logcat
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * PROTOTYPE — not for production.
 *
 * Answers one question: can the `:pir` process route its traffic (incl. WebView + DNS) around our own VPN
 * by calling [ConnectivityManager.bindProcessToNetwork] on the underlying (non-VPN) network, WITHOUT the VPN
 * using `allowBypass()`?
 *
 * Hypothesis: netd lets the VPN owner's UID select any network (same mechanism as VpnService.protect()), and the
 * check is per-UID, so the `:pir` process — same UID as `:vpn` — should be allowed.
 *
 * How to test:
 * 1. Turn on DDG VPN (NetP). Open this screen.
 * 2. "Check IP" -> expect the VPN egress IP. "Load in WebView" -> same.
 * 3. "Bind :pir to underlying network" -> check the returned boolean (false = netd denied it).
 * 4. "Check IP" + "Load in WebView" again -> if the IP is now your real ISP IP, the hypothesis holds.
 * 5. "Unbind" -> IP should go back to the VPN one.
 */
class PirDevVpnBypassActivity : AppCompatActivity() {

    private val connectivityManager by lazy { getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }

    private lateinit var logView: TextView
    private lateinit var webViewContainer: LinearLayout
    private var webView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        log("process=${Application.getProcessName()} uid=${Process.myUid()} pid=${Process.myPid()}")
        logNetworkState()
    }

    override fun onDestroy() {
        webView?.destroy()
        super.onDestroy()
    }

    private fun buildUi(): ScrollView {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        fun button(label: String, onClick: () -> Unit) = root.addView(
            Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { onClick() }
            },
        )

        button("Show network state") { logNetworkState() }
        button("Bind :pir to underlying network") { bindToUnderlying() }
        button("Unbind (back to default/VPN)") { unbind() }
        button("Check IP + DNS (Kotlin, HttpURLConnection)") { checkIpFromKotlin() }
        button("Load IP in NEW WebView") { loadIpInNewWebView() }
        button("UDP STUN check (process / VPN socket / underlying socket)") { stunChecks() }
        button("Load Cloudflare trace x$TRACE_LOADS in NEW WebView") { loadTraceInNewWebView() }
        button("Clear log") { logView.text = "" }

        webViewContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(webViewContainer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        logView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
        }
        root.addView(logView)

        return ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        }
    }

    private fun underlyingNetwork(): Network? {
        // Prefer Wi-Fi, then cellular; must be a real (non-VPN) network with internet.
        @Suppress("DEPRECATION")
        val candidates = connectivityManager.allNetworks.mapNotNull { n ->
            connectivityManager.getNetworkCapabilities(n)?.let { n to it }
        }.filter { (_, caps) ->
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        return candidates.firstOrNull { it.second.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }?.first
            ?: candidates.firstOrNull { it.second.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }?.first
            ?: candidates.firstOrNull()?.first
    }

    private fun logNetworkState() {
        val active = connectivityManager.activeNetwork
        val activeIsVpn = connectivityManager.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        log("active=$active isVpn=$activeIsVpn bound=${connectivityManager.boundNetworkForProcess}")
        @Suppress("DEPRECATION")
        connectivityManager.allNetworks.forEach { n ->
            val caps = connectivityManager.getNetworkCapabilities(n)
            log("  net=$n ${caps?.describe()}")
        }
        log("  underlying candidate=${underlyingNetwork()}")
    }

    private fun NetworkCapabilities.describe(): String = buildList {
        if (hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
        if (hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WIFI")
        if (hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("CELL")
        if (hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) add("INTERNET")
        if (hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) add("VALIDATED")
    }.joinToString(",")

    private fun bindToUnderlying() {
        val network = underlyingNetwork()
        if (network == null) {
            log("BIND: no underlying non-VPN network found")
            return
        }
        // Returns false if netd refuses (e.g. EPERM because this UID may not use that network).
        val ok = connectivityManager.bindProcessToNetwork(network)
        log("BIND: bindProcessToNetwork($network) -> $ok, bound=${connectivityManager.boundNetworkForProcess}")
    }

    private fun unbind() {
        val ok = connectivityManager.bindProcessToNetwork(null)
        log("UNBIND: bindProcessToNetwork(null) -> $ok, bound=${connectivityManager.boundNetworkForProcess}")
    }

    private fun checkIpFromKotlin() {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dns = InetAddress.getAllByName(IP_HOST).joinToString { it.hostAddress.orEmpty() }
                    val conn = (URL("https://$IP_HOST/?cb=${System.nanoTime()}").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10_000
                        readTimeout = 10_000
                        useCaches = false
                    }
                    val ip = try {
                        conn.inputStream.bufferedReader().readText().trim()
                    } finally {
                        conn.disconnect()
                    }
                    "egressIp=$ip dns($IP_HOST)=[$dns]"
                }.getOrElse { "ERROR ${it.javaClass.simpleName}: ${it.message}" }
            }
            log("KOTLIN: $result")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun loadIpInNewWebView() {
        // New WebView each time, but note: Chromium's socket pool is per-process and may reuse a keep-alive connection
        // opened before a bind/unbind. If results look stale, wait ~30s or kill the :pir process and retry.
        webView?.let {
            webViewContainer.removeView(it)
            it.destroy()
        }
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    view.evaluateJavascript("document.body.innerText") { body -> log("WEBVIEW: egressIp=$body") }
                }
            }
            clearCache(true)
        }
        webViewContainer.addView(webView, LinearLayout.LayoutParams(MATCH_PARENT, 200))
        webView?.loadUrl("https://$IP_HOST/?cb=${System.nanoTime()}")
    }

    /**
     * Tells apart two explanations for QUIC leaking into the VPN after bindProcessToNetwork():
     *  - "process": plain UDP socket, relies on the process binding only. Real IP => the OS honours the bind for UDP.
     *  - "vpn-socket": UDP socket explicitly bound to the default (VPN) network, mimicking what Chromium does for QUIC
     *    when it pins sockets to the default network. VPN IP => an explicit per-socket bind overrides the process bind.
     *  - "underlying-socket": control, explicitly bound to Wi-Fi/cell. Should always be the real IP.
     */
    private fun stunChecks() {
        val vpnNetwork = connectivityManager.activeNetwork
            ?.takeIf { connectivityManager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
        val underlying = underlyingNetwork()
        log("STUN: bound=${connectivityManager.boundNetworkForProcess} vpn=$vpnNetwork underlying=$underlying")
        lifecycleScope.launch {
            listOf("process" to null, "vpn-socket" to vpnNetwork, "underlying-socket" to underlying).forEach { (label, network) ->
                if (label != "process" && network == null) {
                    log("STUN[$label]: skipped, no such network")
                    return@forEach
                }
                val result =
                    withContext(
                        Dispatchers.IO,
                    ) { runCatching { stunMappedAddress(network) }.getOrElse { "ERROR ${it.javaClass.simpleName}: ${it.message}" } }
                log("STUN[$label]: mapped=$result")
            }
        }
    }

    private fun stunMappedAddress(network: Network?): String {
        val server = (network?.getAllByName(STUN_HOST) ?: InetAddress.getAllByName(STUN_HOST))
            .first { it is java.net.Inet4Address }
        java.net.DatagramSocket().use { socket ->
            socket.soTimeout = 5_000
            network?.bindSocket(socket)
            val txId = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
            val request = java.nio.ByteBuffer.allocate(20)
                .putShort(0x0001)
                .putShort(0)
                .putInt(STUN_MAGIC_COOKIE)
                .put(txId)
                .array()
            socket.send(java.net.DatagramPacket(request, request.size, server, STUN_PORT))
            val buf = ByteArray(512)
            val response = java.net.DatagramPacket(buf, buf.size)
            socket.receive(response)
            return parseXorMappedAddress(java.nio.ByteBuffer.wrap(buf, 0, response.length)) ?: "unparsed (${response.length} bytes)"
        }
    }

    private fun parseXorMappedAddress(bb: java.nio.ByteBuffer): String? {
        bb.position(20)
        while (bb.remaining() >= 4) {
            val type = bb.short.toInt() and 0xFFFF
            val len = bb.short.toInt() and 0xFFFF
            val start = bb.position()
            if (type == 0x0020 && len >= 8 && bb.get(start + 1).toInt() == 0x01) {
                val port = (bb.getShort(start + 2).toInt() and 0xFFFF) xor (STUN_MAGIC_COOKIE ushr 16)
                val ip = bb.getInt(start + 4) xor STUN_MAGIC_COOKIE
                val bytes = java.nio.ByteBuffer.allocate(4).putInt(ip).array()
                return "${InetAddress.getByAddress(bytes).hostAddress}:$port"
            }
            bb.position(start + ((len + 3) and 3.inv()))
        }
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun loadTraceInNewWebView() {
        webView?.let {
            webViewContainer.removeView(it)
            it.destroy()
        }
        var load = 1
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    view.evaluateJavascript("document.body.innerText") { body ->
                        val fields = body.replace("\\n", "\n").lines().filter { it.startsWith("ip=") || it.startsWith("http=") }
                        log("TRACE $load: ${fields.joinToString(" ")}")
                        if (load < TRACE_LOADS) {
                            load++
                            view.loadUrl("$TRACE_URL?cb=${System.nanoTime()}")
                        }
                    }
                }
            }
            clearCache(true)
        }
        webViewContainer.addView(webView, LinearLayout.LayoutParams(MATCH_PARENT, 200))
        webView?.loadUrl("$TRACE_URL?cb=${System.nanoTime()}")
    }

    private fun log(message: String) {
        logcat(tag = LOG_TAG) { message }
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        runOnUiThread { logView.append("$ts $message\n") }
    }

    companion object {
        private const val LOG_TAG = "PIR-VPN-PROTO"
        private const val IP_HOST = "api.ipify.org"
        private const val STUN_HOST = "stun.l.google.com"
        private const val STUN_PORT = 19302
        private const val STUN_MAGIC_COOKIE = 0x2112A442
        private const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
        private const val TRACE_LOADS = 5
    }
}
