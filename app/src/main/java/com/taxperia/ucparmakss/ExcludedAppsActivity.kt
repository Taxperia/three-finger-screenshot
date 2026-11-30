package com.taxperia.ucparmakss

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import java.text.Collator
import java.util.Locale
import kotlin.concurrent.thread

/** Hareketin hiç çalışmayacağı uygulamaları seçme ekranı. */
class ExcludedAppsActivity : Activity() {

    private data class AppItem(val pkg: String, val label: String, val icon: Drawable, val game: Boolean)

    private var all = listOf<AppItem>()
    private var shown = listOf<AppItem>()
    private val selected = HashSet<String>()
    private lateinit var adapter: BaseAdapter

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Hariç tutulan uygulamalar"
        selected += Prefs.excluded(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(dp(12), dp(8), dp(12), 0)
        }
        val search = EditText(this).apply { hint = "Uygulama ara"; setSingleLine() }
        root.addView(search, LinearLayout.LayoutParams(-1, -2))
        val progress = ProgressBar(this)
        root.addView(progress, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })
        val list = ListView(this)
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(position: Int) = shown[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val row = (convertView as? LinearLayout) ?: makeRow()
                val item = shown[position]
                (row.getChildAt(0) as ImageView).setImageDrawable(item.icon)
                (row.getChildAt(1) as TextView).text = if (item.game) "${item.label}  🎮" else item.label
                (row.getChildAt(2) as CheckBox).isChecked = item.pkg in selected
                return row
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val pkg = shown[position].pkg
            if (!selected.remove(pkg)) selected += pkg
            Prefs.setExcluded(this, selected)
            adapter.notifyDataSetChanged()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = filter(s?.toString() ?: "")
        })

        thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val collator = Collator.getInstance(Locale("tr", "TR"))
            val items = pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != packageName }
                .map { ai ->
                    AppItem(ai.packageName, ai.loadLabel(pm).toString(), ai.loadIcon(pm), Prefs.isGame(this, ai.packageName))
                }
                .sortedWith(compareBy<AppItem> { it.pkg !in selected }.thenBy { !it.game }.thenComparator { a, b -> collator.compare(a.label, b.label) })
            runOnUiThread {
                all = items
                progress.visibility = View.GONE
                filter(search.text.toString())
            }
        }
    }

    private fun filter(q: String) {
        val query = q.trim().lowercase(Locale("tr", "TR"))
        shown = if (query.isEmpty()) all else all.filter {
            it.label.lowercase(Locale("tr", "TR")).contains(query) || it.pkg.contains(query)
        }
        adapter.notifyDataSetChanged()
    }

    private fun makeRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(8), dp(4), dp(8))
        addView(ImageView(context), LinearLayout.LayoutParams(dp(40), dp(40)))
        addView(TextView(context).apply { textSize = 16f; setPadding(dp(14), 0, dp(8), 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(CheckBox(context).apply { isClickable = false; isFocusable = false }, LinearLayout.LayoutParams(-2, -2))
    }
}
