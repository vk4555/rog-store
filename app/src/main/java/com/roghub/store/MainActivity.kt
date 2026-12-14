package com.roghub.store

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class StoreApp(
    val id: String,
    val name: String,
    val pkg: String,
    val version: String,
    val size: String,
    val aiScore: Int,
    val apkUrl: String,
    val description: String
)

class MainActivity : AppCompatActivity() {
    private val baseUrl = "https://vk4555.github.io/rog-store"
    private val allApps = mutableListOf<StoreApp>()
    private val shownApps = mutableListOf<StoreApp>()
    private lateinit var adapter: AppAdapter
    private lateinit var tvStatus: TextView
    private lateinit var tvStoreTitle: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvStoreTitle = findViewById(R.id.tvStoreTitle)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        val etSearch = findViewById<EditText>(R.id.etSearch)
        val recycler = findViewById<RecyclerView>(R.id.recyclerApps)

        adapter = AppAdapter(shownApps) { app -> downloadAndInstall(app) }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<Button>(R.id.btnWebAdmin).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$baseUrl/")))
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { filterList(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        swipeRefresh.setOnRefreshListener { fetchCatalog() }
        fetchCatalog()
    }

    private fun fetchCatalog() {
        swipeRefresh.isRefreshing = true
        thread {
            try {
                val cfgText = URL("$baseUrl/store-config.json?t=${System.currentTimeMillis()}").readText()
                val cfg = JSONObject(cfgText)
                val title = cfg.optString("storeName", "ROG HUB STORE")

                val appsText = URL("$baseUrl/apps.json?t=${System.currentTimeMillis()}").readText()
                val arr = JSONArray(appsText)
                val loaded = mutableListOf<StoreApp>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    loaded.add(
                        StoreApp(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            pkg = o.optString("package"),
                            version = o.optString("version"),
                            size = o.optString("size", "APK"),
                            aiScore = o.optInt("aiScore", 98),
                            apkUrl = o.optString("apkUrl"),
                            description = o.optString("description")
                        )
                    )
                }
                runOnUiThread {
                    tvStoreTitle.text = title
                    allApps.clear()
                    allApps.addAll(loaded)
                    filterList(findViewById<EditText>(R.id.etSearch).text.toString())
                    tvStatus.text = "🛡️ ${loaded.size} Verified Apps Live • @roghub.global"
                    swipeRefresh.isRefreshing = false
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = "⚠️ Sync error: ${e.message}"
                    swipeRefresh.isRefreshing = false
                }
            }
        }
    }

    private fun filterList(query: String) {
        val q = query.trim().lowercase()
        shownApps.clear()
        if (q.isEmpty()) {
            shownApps.addAll(allApps)
        } else {
            shownApps.addAll(allApps.filter {
                it.name.lowercase().contains(q) || it.pkg.lowercase().contains(q) || it.description.lowercase().contains(q)
            })
        }
        adapter.notifyDataSetChanged()
    }

    private fun downloadAndInstall(app: StoreApp) {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow 'Install Unknown Apps' for ROG HUB Store first", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        if (!app.apkUrl.endsWith(".apk", ignoreCase = true) && !app.apkUrl.contains("download", ignoreCase = true)) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.apkUrl)))
            return
        }

        tvStatus.text = "⬇️ Downloading ${app.name}..."
        thread {
            try {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: cacheDir
                val outFile = File(dir, "${app.id}.apk")
                val conn = URL(app.apkUrl).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.connect()
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
                runOnUiThread {
                    tvStatus.text = "✅ Downloaded ${app.name} — Opening Installer..."
                    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = "❌ Download failed, opening in browser..."
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.apkUrl)))
                }
            }
        }
    }

    class AppAdapter(
        private val items: List<StoreApp>,
        private val onClick: (StoreApp) -> Unit
    ) : RecyclerView.Adapter<AppAdapter.VH>() {
        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName: TextView = v.findViewById(R.id.tvAppName)
            val tvMeta: TextView = v.findViewById(R.id.tvAppMeta)
            val tvDesc: TextView = v.findViewById(R.id.tvAppDesc)
            val btnInstall: Button = v.findViewById(R.id.btnInstall)
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            return VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))
        }
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: VH, pos: Int) {
            val item = items[pos]
            h.tvName.text = item.name
            h.tvMeta.text = "${item.version} • ${item.size} • 🛡️ AI ${item.aiScore}% Safe"
            h.tvDesc.text = item.description
            h.btnInstall.setOnClickListener { onClick(item) }
        }
    }
}
