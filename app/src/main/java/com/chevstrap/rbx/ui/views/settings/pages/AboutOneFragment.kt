package com.chevstrap.rbx.ui.views.settings.pages

import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ConfigManager
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.ui.viewModels.MethodAction
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class AboutOneFragment : Fragment() {
    private val rows = NullSampleRows { context }
    private var textviewDesc: TextView? = null
    var manager: ConfigManager? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.page_fragment, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        manager = ConfigManager.instance
        App.savedFragmentActivity = requireActivity()

        textviewDesc = view.findViewById(R.id.textview_desc)
        textviewDesc?.text = ResourceManagerEx.getStringOrEmpty(
            requireContext(),
            R.string.about_description
        )

        val parent = view.findViewById<LinearLayout>(R.id.linear2)
        rows.reset()
        AboutOne.addEveryPresets(requireContext(), parent, this)
    }

    override fun onDestroyView() {
        textviewDesc = null
        rows.reset()
        super.onDestroyView()
    }

    fun addSection(parent: LinearLayout?, text: String?) {
        if (parent == null) return
        rows.section(parent, text.orEmpty())
    }

    fun addButton(
        name: String?,
        description: String?,
        method: MethodAction,
        icon: Int
    ) {
        rows.action(title = name.orEmpty(), subtitle = description, icon = icon, method = method, chevron = true)
    }

    fun addContributor(name: String, description: String, avatarUrl: String, method: MethodAction) {
        val ctx = context ?: return
        val row = rows.row(title = name, subtitle = description, icon = R.drawable.lucide_user,
            control = LauncherSampleUi.chevron(ctx), onClick = { method.invoke() }) ?: return
        if (name.equals("proto-pawz", ignoreCase = true)) {
            row.findViewWithTag<TextView>(LauncherSampleUi.SUBTITLE_TAG)?.let { loadContributionCount(ctx.applicationContext, it) }
        }
        val avatar = row.findViewWithTag<ImageView>(LauncherSampleUi.ICON_TAG) ?: return
        val size = LauncherSampleUi.px(ctx, 36f)
        avatar.layoutParams = avatar.layoutParams.apply { width = size; height = size }
        avatar.tag = avatarUrl
        val cached = avatars.get(avatarUrl)
        if (cached != null) {
            showAvatar(avatar, cached)
            return
        }
        val target = WeakReference(avatar)
        avatarLoader.execute {
            val bitmap = try {
                (URL(avatarUrl).openConnection() as HttpURLConnection).run {
                    connectTimeout = 5000
                    readTimeout = 5000
                    try { inputStream.use { BitmapFactory.decodeStream(it) } } finally { disconnect() }
                }
            } catch (_: Exception) { null } ?: return@execute
            avatars.put(avatarUrl, bitmap)
            avatarMain.post {
                target.get()?.takeIf { it.tag == avatarUrl }?.let { showAvatar(it, bitmap) }
            }
        }
    }

    companion object {
        private val avatarLoader = Executors.newFixedThreadPool(2)
        private val avatarMain = Handler(Looper.getMainLooper())
        private val avatars = object : LruCache<String, Bitmap>(1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }

        private fun loadContributionCount(context: android.content.Context, view: TextView) {
            val preferences = context.getSharedPreferences("github_contributors", android.content.Context.MODE_PRIVATE)
            val cached = preferences.getInt("proto_pawz_all_branches_count", -1)
            fun description(count: Int) = if (count < 0) "Larper, contributions unavailable, wife" else "Larper, $count ${if (count == 1) "contribution" else "contributions"}, wife"
            view.text = description(cached)
            if (cached >= 0 && System.currentTimeMillis() - preferences.getLong("proto_pawz_all_branches_updated", 0L) < 60 * 60_000L) return
            val target = WeakReference(view)
            avatarLoader.execute {
                val count = try {
                    val headers = mapOf("User-Agent" to "Nullstrap/${com.chevstrap.rbx.BuildConfig.VERSION_NAME}")
                    val branches = mutableListOf<String>()
                    var page = 1
                    while (true) {
                        val data = com.chevstrap.rbx.utility.HTTPFetcher.getJson(
                            "https://api.github.com/repos/KohaPaws/Nullstrap/branches?per_page=100&page=$page",
                            headers
                        ) as? org.json.JSONArray ?: error("Invalid branch response")
                        for (index in 0 until data.length()) {
                            val name = data.optJSONObject(index)?.optString("name").orEmpty()
                            check(name.isNotBlank()) { "Invalid branch name" }
                            branches.add(name)
                        }
                        if (data.length() < 100) break
                        check(++page <= 100) { "Too many branch pages" }
                    }
                    // Branches often share history; count each authored commit only once.
                    val commits = mutableSetOf<String>()
                    for (branch in branches) {
                        val encoded = java.net.URLEncoder.encode(branch, "UTF-8")
                        page = 1
                        while (true) {
                            val data = com.chevstrap.rbx.utility.HTTPFetcher.getJson(
                                "https://api.github.com/repos/KohaPaws/Nullstrap/commits?author=proto-pawz&sha=$encoded&per_page=100&page=$page",
                                headers
                            ) as? org.json.JSONArray ?: error("Invalid commit response")
                            for (index in 0 until data.length()) {
                                val sha = data.optJSONObject(index)?.optString("sha").orEmpty()
                                check(sha.isNotBlank()) { "Invalid commit SHA" }
                                commits.add(sha)
                            }
                            if (data.length() < 100) break
                            check(++page <= 100) { "Too many commit pages" }
                        }
                    }
                    commits.size
                } catch (_: Exception) { null }
                if (count != null) {
                    preferences.edit()
                        .putInt("proto_pawz_all_branches_count", count)
                        .putLong("proto_pawz_all_branches_updated", System.currentTimeMillis())
                        .apply()
                    avatarMain.post { target.get()?.text = description(count) }
                }
            }
        }

        private fun showAvatar(view: ImageView, bitmap: Bitmap) {
            view.imageTintList = null
            view.setPadding(0, 0, 0, 0)
            view.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(android.graphics.Color.TRANSPARENT) }
            view.clipToOutline = true
            view.scaleType = ImageView.ScaleType.CENTER_CROP
            view.setImageBitmap(bitmap)
        }
    }
}
