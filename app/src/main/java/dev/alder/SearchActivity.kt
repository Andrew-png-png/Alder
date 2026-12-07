package dev.alder

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import java.util.Locale
import java.text.Normalizer
import java.util.concurrent.Future

/** More complete title matches lead; ties retain the installed add-ons' order. */
internal fun <T> rankSearchTitles(items: List<T>, query: String, rating: (T) -> Double? = { null }, title: (T) -> String): List<T> {
    fun words(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    val wanted = words(query)
    if (wanted.isEmpty()) return items
    val articles = setOf("the", "a", "an")
    // "matrix" finds "The Matrix" as fully as the short film "Matrix"; then the better-rated title goes first.
    return items.sortedWith(compareBy<T> { item ->
        val actual = words(title(item)).let { if (wanted.first() !in articles && it.firstOrNull() in articles) it.drop(1) else it }
        when {
            actual == wanted -> 0
            actual.take(wanted.size) == wanted -> 1
            wanted.all { it in actual } -> 2
            actual.joinToString(" ").contains(wanted.joinToString(" ")) -> 3
            else -> 4
        }
    }.thenByDescending { rating(it) ?: 0.0 })
}

/**
 * What a render of [sections] shows, in order: the same key means the same rows, so a late add-on that adds nothing
 * redraws nothing. Each card is given by its id, poster and name, so a preferred add-on's answer with another poster
 * for the same title still redraws.
 */
internal fun searchRenderKey(sections: Map<String, List<String>>, query: String): String =
    query + "|" + sections.entries.joinToString("|") { (label, cards) -> label + ":" + cards.joinToString(",") }

internal fun <T> searchAnswersInAddonOrder(answers: Array<List<T>?>): List<T> = answers.filterNotNull().flatten()

/** House Lights search, as Stremio's TV app does it: the Android TV keyboard, title completions while typing, results on Search. */
class SearchActivity : Screen() {
    private lateinit var art: ImageView
    private lateinit var artBack: ImageView
    private lateinit var input: EditText
    private lateinit var clearSearch: View
    private lateinit var resultCount: TextView
    private lateinit var recentBox: LinearLayout
    private lateinit var results: LinearLayout
    private lateinit var resultsScroll: ScrollView
    private lateinit var hero: View
    private lateinit var heroLogo: ImageView
    private lateinit var heroName: TextView
    private lateinit var heroFacts: TextView
    private lateinit var heroAbout: TextView
    private lateinit var heroRatings: LinearLayout
    private lateinit var field: LinearLayout
    private lateinit var headerBar: View
    private lateinit var nav: LinearLayout
    private var navTabIds = emptyList<String>()
    private val cards = mutableListOf<MediaCardView>()
    private var firstResult: View? = null
    private var resultsAction: View? = null
    private var focused: Meta? = null
    private var rendered: String? = null // [searchRenderKey] of what's on screen
    private var request = 0
    private var userMovedFocus = false
    private val searchTasks = mutableListOf<Future<*>>()
    private val suggestTyped = Runnable { fetchSuggestions() }
    private var suggestRequest = 0
    private var searchStartedAt = 0L
    private lateinit var suggestBox: LinearLayout
    private val suggestionRows = mutableListOf<View>()
    private var firstRecent: View? = null
    override val backdrop get() = art

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = authKey ?: return finish()
        art = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
        artBack = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val width = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val height = resources.displayMetrics.heightPixels / resources.displayMetrics.density
        val root = FrameLayout(this).apply { setBackgroundColor(BASE); clipChildren = false }
        root.addView(artBack, FrameLayout.LayoutParams(-1, -1))
        root.addView(art, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xA60E0C0A.toInt(), 0x8C0E0C0A.toInt(), 0x660E0C0A, 0x1A0E0C0A))
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xF70E0C0A.toInt(), 0xBF0E0C0A.toInt(), 0x000E0C0A))
        }, FrameLayout.LayoutParams(-1, dp(260), Gravity.BOTTOM))
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x8C0E0C0A.toInt(), 0x000E0C0A))
        }, FrameLayout.LayoutParams(-1, dp(80), Gravity.TOP))
        headerBar = header()
        root.addView(headerBar, FrameLayout.LayoutParams(-1, dp(76)))

        field = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(10), 0)
        }
        field.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_search)
            imageTintList = ColorStateList.valueOf(TEXT_2)
        }, LinearLayout.LayoutParams(dp(15), dp(15)))
        input = EditText(this).apply {
            id = View.generateViewId()
            hint = getString(R.string.nav_search)
            setHintTextColor(TEXT_3)
            setTextColor(TEXT)
            textSize = BODY
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            showSoftInputOnFocus = true // the TV's own Leanback keyboard, as Stremio uses
            background = null
            setPadding(dp(10), 0, dp(5), 0)
            setSelectAllOnFocus(false)
        }
        field.addView(input, LinearLayout.LayoutParams(0, dp(34), 1f))
        resultCount = text("", SMALL, color = TEXT_3)
        field.addView(resultCount)
        val clear = ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            imageTintList = ColorStateList.valueOf(TEXT_2)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            contentDescription = getString(R.string.search_clear)
            visibility = View.GONE
            rowFocus(11)
            setOnClickListener {
                input.setText("")
                search(false)
                focusField()
            }
        }
        field.addView(clear, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(4) })
        clearSearch = clear
        val fieldRest = glassOver(field, 17, shade = FROST_DENSE)
        val fieldFocused = glass(17, focused = true)
        field.background = fieldRest
        input.setOnFocusChangeListener { _, has ->
            field.background = if (has) fieldFocused else fieldRest
        }
        input.setOnClickListener { focusField() }
        root.addView(field, FrameLayout.LayoutParams(dp(284), dp(34)).apply { leftMargin = dp(PAD); topMargin = dp(88) })

        recentBox = column(Gravity.START).apply { clipChildren = false; clipToPadding = false }
        root.addView(recentBox, FrameLayout.LayoutParams(dp(284), -2).apply { leftMargin = dp(PAD); topMargin = dp(132) })
        // The title completions sit in a panel just above the TV keyboard, the way YouTube's search shows them. The
        // activity resizes for the keyboard, so this bottom-anchored panel's edge is the keyboard's top edge.
        suggestBox = column(Gravity.START).apply {
            clipChildren = false
            clipToPadding = false
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = glassOver(this, 14, shade = FROST_DENSE)
        }
        root.addView(suggestBox, FrameLayout.LayoutParams(dp(520), -2, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(PAD); bottomMargin = dp(18)
        })
        showRecent()

        heroLogo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_START
            adjustViewBounds = true
            maxHeight = dp(55)
        }
        heroName = text("", SERIF_HERO, serif = true).onArt().apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        heroFacts = text("", SMALL, color = TEXT_2).onArt()
        heroRatings = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        heroAbout = text("", BODY, color = TEXT).onArt().apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        hero = column(Gravity.START).apply {
            addView(heroLogo, LinearLayout.LayoutParams(-2, dp(55)))
            addView(heroName, LinearLayout.LayoutParams(-1, -2))
            addView(LinearLayout(this@SearchActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(heroFacts)
                addView(heroRatings)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            addView(heroAbout, LinearLayout.LayoutParams(dp(HERO_W), -2).apply { topMargin = dp(6) })
            visibility = View.INVISIBLE
        }
        root.addView(hero, FrameLayout.LayoutParams(dp((width - 408).toInt()), -2).apply {
            leftMargin = dp(360); topMargin = dp(84)
        })
        results = column(Gravity.START).apply { setPadding(0, 0, 0, dp(32)) }
        resultsScroll = object : ScrollView(this) {
            override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect) = 0
        }.apply {
            isVerticalScrollBarEnabled = false
            outlineProvider = ViewOutlineProvider.BOUNDS
            clipToOutline = true
            addView(results)
        }
        // Runs to the screen's right edge, as Home's rows do: stopping 48 dp short sliced the last poster in half.
        root.addView(resultsScroll, FrameLayout.LayoutParams(dp((width - 360).toInt()), dp((height - 232).toInt())).apply {
            leftMargin = dp(360); topMargin = dp(232)
        })
        window.setBackgroundDrawable(null)
        setContentView(root)
        root.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ -> userMovedFocus = true }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                clear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                // Typing only suggests titles; results wait for Search, as Stremio's TV app does. A search already in
                // flight for the old text runs out; pressing Search replaces it.
                main.removeCallbacks(suggestTyped)
                if (!s.isNullOrEmpty()) main.postDelayed(suggestTyped, SUGGEST_PAUSE)
                else { renderSuggestions(emptyList()); search(false) }
            }
        })
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                main.removeCallbacks(suggestTyped)
                renderSuggestions(emptyList()) // the keyboard's completions go with the keyboard; the results take over
                hideKeyboard()
                search(true)
            }
            true
        }
        input.post { focusField() }
        search(false)
    }

    /**
     * The quick title completions Stremio's TV app shows while typing: IMDb's public suggest feed, one fast request per
     * pause (250 ms), no add-on involved. Only real titles (an IMDb id) are kept.
     */
    private fun fetchSuggestions() {
        val query = input.text.toString().trim()
        val token = ++suggestRequest
        if (query.length <= 2) { renderSuggestions(emptyList()); return }
        background({
            runCatching { QuickSearch.parse(Http.get(QuickSearch.url(query), timeoutMs = 3_000, strict = true)) }
                .getOrDefault(emptyList())
        }) { answer ->
            if (token != suggestRequest || isDestroyed) return@background
            renderSuggestions(answer.getOrDefault(emptyList()).distinctBy { it.id }.take(SUGGESTIONS))
        }
    }

    /** Gives the field focus and the TV's own keyboard, the way Stremio's search bar does. */
    private fun focusField() {
        input.requestFocus()
        main.postDelayed({
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 120)
    }

    private fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
    }

    override fun onResume() {
        super.onResume()
        if (::nav.isInitialized) updateNavTabs()
    }

    // The add-ons' catalog types, for Live and the per-type tabs that Home shows too.
    private var catalogTypes: List<String> = emptyList()

    private fun header(): View {
        val profile = Profiles.active(this)
        val bar = FrameLayout(this).apply { setPadding(dp(PAD), dp(18), dp(PAD), dp(6)) }
        val avatar = text(profile?.name?.take(1)?.uppercase() ?: "A", SMALL, bold = true, color = TUNGSTEN).apply {
            gravity = Gravity.CENTER
            contentDescription = getString(R.string.nav_profile)
            val rest = glassOver(this, 20)
            fun style(focused: Boolean) {
                background = if (focused) glass(20, true) else rest
                setTextColor(TUNGSTEN)
                grow(focused).start()
            }
            style(false)
            isFocusable = true
            setOnFocusChangeListener { _, has -> style(has) }
            setOnClickListener {
                choose(profile?.name ?: getString(R.string.nav_profile), listOf(
                    getString(R.string.menu_switch_profile), getString(R.string.menu_settings)
                )) { picked ->
                    startActivity(Intent(this@SearchActivity,
                        if (picked == 0) ProfilesActivity::class.java else SettingsActivity::class.java)
                        .apply { if (picked == 0) {
                            putExtra("pick", true)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        } })
                }
            }
        }
        val dot = View(this).apply {
            background = rounded(TUNGSTEN, 4)
            elevation = dp(4).toFloat()
            visibility = View.GONE
        }
        val avatarBox = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            addView(avatar, FrameLayout.LayoutParams(dp(30), dp(30)))
            addView(dot, FrameLayout.LayoutParams(dp(8), dp(8), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(1)
                marginEnd = dp(1)
            })
        }
        bar.addView(avatarBox, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.START or Gravity.CENTER_VERTICAL))
        nav = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val searchTab = FrameLayout(this).apply {
            isFocusable = true
            contentDescription = getString(R.string.nav_search)
            addView(ImageView(this@SearchActivity).apply {
                setImageResource(R.drawable.ic_search)
                imageTintList = ColorStateList.valueOf(TEXT)
            }, FrameLayout.LayoutParams(dp(17), dp(17), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(4) })
            addView(View(this@SearchActivity).apply { background = rounded(TUNGSTEN, 3) },
                FrameLayout.LayoutParams(dp(3), dp(3), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(2) })
            setOnFocusChangeListener { _, has -> background = if (has) glass(18, true) else null }
            setOnClickListener { input.requestFocus() }
        }
        nav.addView(searchTab, LinearLayout.LayoutParams(dp(44), dp(30)))
        updateNavTabs()
        background({ Stremio.savedAddons(authKey.orEmpty()).orEmpty().flatMap { a -> a.catalogs.map { it.type } } }) { r ->
            r.getOrNull()?.takeIf { it.isNotEmpty() }?.let { catalogTypes = it; updateNavTabs() }
        }
        nav.background = glassOver(nav, 22, shade = 0.22f, keepPrevious = false)
        bar.addView(nav, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        bar.addView(TextClock(this).apply {
            format12Hour = "h:mm a"
            format24Hour = "HH:mm"
            textSize = SMALL
            setTextColor(TEXT_2)
            typeface = text("", SMALL).typeface
        }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        return bar
    }

    private fun updateNavTabs() {
        // The page goes to MainActivity by its English name; the bar shows it in the viewer's language.
        val pages = mapOf(
            "home" to ("Home" to getString(R.string.tab_home)),
            "discover" to ("Discover" to getString(R.string.tab_discover)),
            "shows" to ("Shows" to getString(R.string.tab_shows)),
            "movies" to ("Movies" to getString(R.string.tab_movies)),
            "live" to ("Live" to getString(R.string.tab_live)),
            "library" to ("My Lobby" to getString(R.string.tab_my_list)),
        )
        val visible = orderTabs(Settings.tabOrder(this), tabsFor(catalogTypes)).filter { Settings.tabShown(this, it) }
        val ids = listOf("home") + visible
        if (ids == navTabIds) return
        val focusedId = nav.focusedChild?.let { navTabIds.getOrNull(nav.indexOfChild(it) - 1) }
        navTabIds = ids
        nav.removeViews(1, nav.childCount - 1)
        ids.forEach { id ->
            // A per-type tab ("type:anime") goes to Home's page of that type, which Home names by the type.
            val (page, words) = pages[id] ?: id.removePrefix("type:").let { it to typeTabName(this, it) }
            nav.addView(text(words, BODY, color = TEXT_2).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
                isFocusable = true
                setOnFocusChangeListener { _, has ->
                    background = if (has) glass(18, true) else null
                    setTextColor(if (has) TEXT else TEXT_2)
                }
                setOnClickListener {
                    startActivity(Intent(this@SearchActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra("page", page))
                    finish()
                }
            }, LinearLayout.LayoutParams(-2, dp(30)).apply { marginStart = dp(4) })
        }
        if (focusedId != null) nav.getChildAt(ids.indexOf(focusedId) + 1).requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val focus = currentFocus
            // Back from the results or the header returns to the field (and its keyboard).
            if (event.keyCode == KeyEvent.KEYCODE_BACK &&
                (resultsScroll.hasFocus() || recentBox.hasFocus() || headerBar.hasFocus() || clearSearch.hasFocus())) {
                if (input.requestFocus()) return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && focus === clearSearch && input.requestFocus()) return true
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && focus === input && clearSearch.visibility == View.VISIBLE && clearSearch.requestFocus()) return true
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && (focus === input || focus === clearSearch)) {
                // The field's Down goes to the completions while they are up, otherwise into the results.
                val down = suggestionRows.firstOrNull() ?: firstRecent ?: firstResult ?: resultsAction
                if (down?.requestFocus() == true) return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && suggestionRows.firstOrNull() === focus) {
                if (input.requestFocus()) return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && suggestionRows.any { it === focus }) {
                if ((firstResult ?: resultsAction)?.requestFocus() == true) return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && cards.any { it === focus }) {
                if (firstResult === focus || cards.indexOfFirst { it === focus } == 0) {
                    if (input.requestFocus()) return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun recentKey() = "recent:${Profiles.active(this)?.id.orEmpty()}"

    private fun recent() = getSharedPreferences("search", MODE_PRIVATE).getString(recentKey(), "").orEmpty()
        .split("\n").filter { it.isNotBlank() }

    private fun remember(query: String) {
        val values = (listOf(query) + recent().filterNot { it.equals(query, ignoreCase = true) }).take(RECENT)
        getSharedPreferences("search", MODE_PRIVATE).edit().putString(recentKey(), values.joinToString("\n")).apply()
        showRecent()
    }

    private fun showRecent(restoreFocus: Boolean = false) {
        recentBox.removeAllViews()
        firstRecent = null
        val values = recent().take(RECENT)
        if (values.isEmpty()) {
            if (restoreFocus) input.requestFocus()
            return
        }
        recentBox.addView(caps(R.string.search_recent, TEXT_3), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        var firstChip: View? = null
        values.chunked(2).forEach { pair ->
            val line = LinearLayout(this).apply { clipChildren = false; clipToPadding = false }
            pair.forEach { query ->
                val chipView = chip(query).apply {
                    textSize = SMALL
                    maxWidth = dp(110)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    contentDescription = getString(R.string.search_recent_hint, query)
                    setOnClickListener {
                        input.setText(query)
                        input.setSelection(query.length)
                        search(true)
                    }
                    setOnLongClickListener {
                        choose(getString(R.string.search_remove_recent),
                            listOf(getString(R.string.search_remove_query, query), getString(R.string.action_cancel))) { picked ->
                            if (picked == 0) {
                                getSharedPreferences("search", MODE_PRIVATE).edit()
                                    .putString(recentKey(), recent().filterNot { it == query }.joinToString("\n")).apply()
                                showRecent(restoreFocus = true)
                            }
                        }
                        true
                    }
                }
                if (firstChip == null) firstChip = chipView
                line.addView(chipView, LinearLayout.LayoutParams(-2, dp(24)).apply { if (line.childCount > 0) marginStart = dp(5) })
            }
            recentBox.addView(line, LinearLayout.LayoutParams(-1, dp(27)))
        }
        recentBox.addView(text(R.string.search_hold_to_remove, SMALL, color = TEXT_3),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        firstRecent = firstChip; if (restoreFocus) (firstChip ?: input).requestFocus()
    }

    private fun resetBackdrop() {
        art.animate().cancel()
        art.tag = null
        art.setImageDrawable(null)
        artBack.setImageDrawable(null)
        art.alpha = 0f
        refrost()
    }

    private fun showLoading() {
        resultsAction = null
        results.removeAllViews()
        results.addView(ring(), LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            topMargin = dp(24)
            marginStart = dp(16)
        })
    }

    private fun showEmpty() {
        resetBackdrop()
        hero.visibility = View.INVISIBLE
        results.removeAllViews()
        val clearBtn = pill(R.string.search_clear).apply {
            setOnClickListener {
                input.setText("")
                search(false)
                focusField()
            }
            setOnKeyListener { _, code, event ->
                if (event.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT)
                    input.requestFocus()
                else false
            }
        }
        resultsAction = clearBtn
        results.addView(column(Gravity.START,
            text(R.string.search_no_matches, BODY, color = TEXT),
            clearBtn.marginTop(14),
        ).apply {
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = glassOver(this, 14, shade = FROST_DENSE)
        })
    }

    private fun showFailed(message: String, retry: () -> Unit): View {
        val card = failed(message, retry)
        val btn = card.getChildAt(1)?.apply {
            setOnKeyListener { _, code, event ->
                if (event.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT)
                    input.requestFocus()
                else false
            }
        }
        resultsAction = btn
        results.addView(card)
        return card
    }

    private fun openTitle(meta: Meta) {
        val query = input.text.toString().trim()
        if (query.isNotEmpty()) remember(query)
        startActivity(Intent(this, DetailsActivity::class.java)
            .putExtra("type", meta.type).putExtra("id", meta.id).putExtra("name", meta.name)
            .putExtra("poster", meta.poster).putExtra("background", meta.background))
    }

    private fun renderSuggestions(list: List<Meta>) {
        suggestBox.removeAllViews()
        suggestionRows.clear()
        if (list.isEmpty()) {
            suggestBox.visibility = View.GONE
            recentBox.visibility = if (input.text.isNullOrEmpty()) View.VISIBLE else View.GONE
            return
        }
        recentBox.visibility = View.GONE
        suggestBox.visibility = View.VISIBLE
        val rows = list.map { meta ->
            text((meta.name + (meta.year?.let { "$DOT${it.take(4)}" } ?: "")), BODY, color = TEXT_2).apply {
                id = View.generateViewId()
                isFocusable = true
                ellipsize = TextUtils.TruncateAt.END
                maxLines = 1
                setPadding(dp(10), dp(7), dp(10), dp(7))
                setOnFocusChangeListener { _, has ->
                    background = if (has) glass(10, true) else null
                    setTextColor(if (has) TEXT else TEXT_2)
                    if (has) show(meta)
                }
                setOnClickListener { openTitle(meta) }
            }.also {
                suggestBox.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
            }
        }
        suggestionRows += rows
        rows.forEachIndexed { i, row ->
            row.nextFocusUpId = if (i == 0) input.id else rows[i - 1].id
            row.nextFocusDownId = if (i == rows.lastIndex) View.NO_ID else rows[i + 1].id
        }
    }

    private fun search(moveFocus: Boolean, previous: Failure? = null) {
        val query = input.text.toString().trim()
        val token = ++request
        searchStartedAt = System.currentTimeMillis()
        userMovedFocus = false
        searchTasks.forEach { it.cancel(true) }
        searchTasks.clear()
        cards.forEach { it.unload() }
        firstResult = null
        resultsAction = null
        cards.clear()
        focused = null
        rendered = null
        hero.visibility = View.INVISIBLE
        resetBackdrop()
        resultsScroll.scrollTo(0, 0)
        resultCount.text = ""
        showLoading()
        if (query.isEmpty()) {
            background({
                val addons = Stremio.savedAddons(authKey.orEmpty()).orEmpty().ifEmpty { Stremio.addons(authKey.orEmpty()) }
                val catalogs = addons.flatMap { it.catalogs }
                    .filter { it.type == "movie" || it.type == "series" }
                // Popular or trending first, then any other; one that fails or comes back empty gives way to the next.
                var lastError: Throwable? = null
                val found = catalogs.sortedByDescending { it.name.contains("popular", true) || it.name.contains("trending", true) }
                    .take(4).asSequence()
                    .map { c ->
                        runCatching { c.addon.savedCatalog(c)?.takeIf { it.isNotEmpty() } ?: c.addon.catalog(c) }
                            .onFailure { lastError = it }
                            .getOrDefault(emptyList())
                            .filterNot { isAddonMessage(it.name) }.take(PER_TYPE)
                    }
                    .firstOrNull { it.isNotEmpty() }.orEmpty()
                if (found.isEmpty() && lastError != null) throw lastError!!
                found
            }) { answer ->
                if (token != request) return@background
                val error = answer.exceptionOrNull()
                if (error != null) FailureLog.record(FailureLog.Operation.SEARCH, failureOf(error))
                val titles = answer.getOrNull().orEmpty()
                if (titles.isEmpty()) {
                    results.removeAllViews()
                    val msg = error?.let { failureMessage(R.string.search_popular_unavailable, failureOf(it)) }
                        ?: getString(R.string.search_popular_unavailable)
                    showFailed(msg) { search(false) }
                } else render(linkedMapOf(getString(R.string.search_popular) to titles), "", false)
            }
            return
        }
        background({ Stremio.savedAddons(authKey.orEmpty()) ?: Stremio.addons(authKey.orEmpty()) }) { loaded ->
            if (token != request) return@background
            val addons = loaded.getOrElse {
                val failure = failureOf(it)
                FailureLog.record(FailureLog.Operation.SEARCH, failure)
                results.removeAllViews()
                showFailed(failureMessage(R.string.search_unavailable, failure, source = "Stremio")) { search(true, failure) }
                return@background
            }
            val answers = arrayOfNulls<List<Meta>>(addons.size)
            var completed = 0
            val failures = arrayOfNulls<Failure>(addons.size)
            var finished = false
            fun update(final: Boolean = false) {
                if (token != request || finished) return
                val found = searchAnswersInAddonOrder(answers)
                    .filter { it.type == "movie" || it.type == "series" }
                    .filterNot { isAddonMessage(it.name) }
                    .distinctBy { it.type to it.id }
                val ranked = rankSearchTitles(found, query, rating = { it.rating?.toDoubleOrNull() }) { it.name }
                    // Real titles (IMDb ids) first: a file from a share add-on never pushes a film below the fold.
                    .sortedByDescending { it.id.startsWith("tt") }
                val sections = linkedMapOf(getString(R.string.tab_movies) to ranked.filter { it.type == "movie" }.take(PER_TYPE),
                    getString(R.string.tab_shows) to ranked.filter { it.type == "series" }.take(PER_TYPE),
                    getString(R.string.tab_anime) to ranked.filter { it.type == "anime" }.take(PER_TYPE))
                    .filterValues { it.isNotEmpty() }
                val settled = final || completed == addons.size
                // A share add-on answers in milliseconds; the metadata one takes a round trip. Hold the files until a
                // real title is in, or a short grace has passed, so the film never appears under its own share files.
                val titlesIn = ranked.any { it.id.startsWith("tt") }
                val graceOver = System.currentTimeMillis() - searchStartedAt >= FILE_GRACE
                if (sections.isNotEmpty() && (titlesIn || settled || graceOver)) {
                    // As Stremio does: the remote lands on the results as soon as the first answer draws, not when the last add-on settles.
                    render(sections, query, moveFocus && !userMovedFocus)
                }
                if (!settled) return
                val failure = searchFailure(failures.filterNotNull(), completed, addons.size)
                // Results that are in are complete enough: a slow add-on never turns them into an "incomplete" notice.
                if (sections.isNotEmpty()) {
                    previous?.let { FailureLog.record(FailureLog.Operation.SEARCH, it, recovered = true) }
                    return
                }
                results.removeAllViews()
                resultCount.text = ""
                if (failure != null) {
                    FailureLog.record(FailureLog.Operation.SEARCH, failure)
                    val message = if (answers.all { it == null }) R.string.search_unavailable else R.string.search_incomplete
                    showFailed(failureMessage(message, failure)) { search(true, failure) }
                    if (moveFocus && !userMovedFocus) resultsAction?.requestFocus()
                } else {
                    previous?.let { FailureLog.record(FailureLog.Operation.SEARCH, it, recovered = true) }
                    showEmpty()
                }
            }
            if (addons.isEmpty()) { update(true); return@background }
            main.postDelayed({ if (!isDestroyed && token == request) { update(true); finished = true } }, SEARCH_WAIT)
            main.postDelayed({ if (!isDestroyed && token == request) update() }, FILE_GRACE)
            addons.forEachIndexed { index, addon ->
                searchTasks += searchPool.submit {
                    val answer = runCatching { addon.searchCatalogs(query, translate = false) }
                    main.post {
                        if (isDestroyed || token != request || finished) return@post
                        completed++
                        answer.fold({ (titles, error) ->
                            answers[index] = titles
                            failures[index] = error?.let(::failureOf)
                        }, { failures[index] = failureOf(it) })
                        update()
                        if (completed == addons.size) finished = true
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        searchTasks.forEach { it.cancel(true) }
        cards.forEach { it.unload() }
        super.onDestroy()
    }

    private fun render(sections: Map<String, List<Meta>>, query: String, moveFocus: Boolean) {
        val selected = (currentFocus?.tag as? String)?.takeIf { resultsScroll.hasFocus() }
        // Each add-on's answer calls this. Rebuilding cards that didn't change cleared their posters (blank tiles while
        // they loaded again) and could move the remote; the same rows stay as they are.
        // ponytail: any change still rebuilds the whole pane; diff rows in place if late add-ons reorder a lot.
        val key = searchRenderKey(sections.mapValues { (_, list) -> list.map { "${it.type}:${it.id}:${it.poster}:${it.background}:${it.name}" } }, query)
        if (key == rendered) {
            if (selected == null && moveFocus) firstResult?.requestFocus()
            return
        }
        rendered = key
        val posters = mutableListOf<() -> Unit>()
        cards.forEach { it.unload() }
        cards.clear()
        firstResult = null
        resultsAction = null
        results.removeAllViews()
        val total = sections.values.sumOf { it.size }
        resultCount.text = if (total == 0 || query.isEmpty()) "" else plural(R.plurals.search_titles, total) // not for Popular
        sections.forEach { (label, list) ->
            val group = column(Gravity.START)
            group.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), 0, dp(PAD), 0)
                addView(text(label, BODY, bold = true).onArt())
                addView(text(list.size.toString(), SMALL, color = TEXT_3).onArt(),
                    LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(9) })
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            val caption = caption("", shade = FROST_DENSE).apply {
                visibility = View.INVISIBLE
                maxWidth = dp(280)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            }
            val rail = HorizontalCardRail(
                screen = this,
                cardGapPx = dp(CARD_GAP_RAIL),
                paddingStartPx = dp(8),
                paddingTopPx = dp(10),
                paddingEndPx = dp(PAD),
                paddingBottomPx = dp(8),
                rightFadePx = dp(30),
                stopAtStart = false,
                cullLeft = true,
            ).apply {
                onScroll = {
                    cards.getOrNull(this.selected)?.takeIf { it.hasFocus() }?.let { card ->
                        caption.translationX = (card.left - scroller.scrollX).toFloat()
                            .coerceIn(0f, (scroller.width - dp(PAD) - caption.width).coerceAtLeast(0).toFloat())
                    }
                }
            }
            list.forEachIndexed { index, meta ->
                rail.appendCard(card(meta, caption, rail, index, index == 0, posters))
            }
            group.addView(rail.scroller, LinearLayout.LayoutParams(-1, dp(POSTER_H + 18)))
            group.addView(caption, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
            results.addView(group, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(24) })
        }
        // The first [Images.THREADS] requests start at once on idle threads; the rest wait in a newest-first queue. So the
        // first cards (the ones on screen) go first, then the rest last card first, which puts the next on-screen card
        // at the front of the queue.
        (posters.take(Images.THREADS) + posters.drop(Images.THREADS).asReversed()).forEach { it() }
        sections.values.firstOrNull()?.firstOrNull()?.let(::show)
        val target = if (selected != null) cards.firstOrNull { it.tag == selected } ?: firstResult else if (moveFocus) firstResult else null
        target?.post { target.requestFocus() }
    }

    private fun card(meta: Meta, caption: TextView, rail: HorizontalCardRail, index: Int, firstInRow: Boolean, posters: MutableList<() -> Unit>): MediaCardView {
        val card = MediaCardView(this, meta.name, meta.poster, meta.background, fadeIn = false, retryOnFailure = true).apply {
            tag = "${meta.type}:${meta.id}"
            dim(true, animate = false)
            setOnFocusChanged { has ->
                dim(!has)
                if (has) {
                    renderSuggestions(emptyList()) // the remote is on the results now: the completions panel steps aside
                    (rail.scroller.parent as? View)?.let { group ->
                        resultsScroll.smoothScrollTo(0, group.top)
                    }
                    caption.text = meta.name + (meta.year?.let { "$DOT${it.take(4)}" } ?: "")
                    caption.visibility = View.VISIBLE
                    rail.scrollToCard(index)
                    caption.post { rail.onScroll?.invoke() }
                    show(meta)
                } else caption.visibility = View.INVISIBLE
            }
            setOnClickListener {
                openTitle(meta)
            }
            if (firstInRow) setOnKeyListener { _, code, event ->
                if (event.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT)
                    input.requestFocus()
                else false
            }
        }
        cards += card
        if (firstResult == null) firstResult = card
        posters += { card.load() }
        return card
    }

    private fun show(meta: Meta) {
        if (focused?.type == meta.type && focused?.id == meta.id) return
        focused = meta
        hero.visibility = View.VISIBLE
        val url = meta.background ?: meta.poster
        if (url != null && url != art.tag) {
            art.animate().cancel()
            if (art.drawable != null) artBack.setImageDrawable(art.drawable)
            art.alpha = 0f
            Images.load(url, art, resources.displayMetrics.widthPixels, urgent = true, failed = {
                if (focused === meta) {
                    art.setImageDrawable(artBack.drawable)
                    art.alpha = 1f
                    refrost()
                }
            }) {
                if (focused === meta) {
                    art.enter(PAGE_MS).alpha(1f).withEndAction {
                        if (focused === meta) artBack.setImageDrawable(null)
                    }.start()
                    refrost()
                }
            }
        } else if (url == null) {
            resetBackdrop()
        }
        heroName.text = meta.name
        heroLogo.tag = null
        heroLogo.setImageDrawable(null)
        heroName.visibility = View.VISIBLE
        heroLogo.visibility = View.GONE
        Images.load(meta.logo ?: Images.logoFor(meta.id), heroLogo, dp(260), urgent = true) {
            if (focused === meta) { heroLogo.visibility = View.VISIBLE; heroName.visibility = View.GONE }
        }
        val length = if (hasEpisodes(meta.type, meta.videos)) {
            meta.videos.map { it.season }.filter { it > 0 }.distinct().size.takeIf { it > 0 }?.let { plural(R.plurals.seasons, it) }
        } else meta.runtime?.let(::runtime)
        val factsText = listOfNotNull(meta.year, meta.genres.firstOrNull(), length).joinToString(DOT)
        val ratings = shownRatings(Settings.ratings(this), meta.rating, null)
        heroFacts.text = if (factsText.isNotEmpty() && ratings.isNotEmpty()) "$factsText$DOT" else factsText
        heroRatings.removeAllViews()
        addRatings(heroRatings, ratings, firstGap = 0)
        val description = meta.description.orEmpty()
        heroAbout.text = description
        heroAbout.visibility = if (meta.description.isNullOrBlank()) View.GONE else View.VISIBLE
        heroAbout.post {
            if (focused !== meta || heroAbout.text.toString() != description) return@post
            val layout = heroAbout.layout ?: return@post
            if (layout.lineCount >= 2 && layout.getEllipsisCount(1) > 0) {
                val end = layout.getLineStart(1) + layout.getEllipsisStart(1)
                heroAbout.text = synopsisAtSentence(description, end)
            }
        }
    }

    private companion object {
        const val RECENT = 4
        const val PER_TYPE = 12
        const val SUGGESTIONS = 5
        const val SUGGEST_PAUSE = 200L
        const val SEARCH_WAIT = 6000L
        const val FILE_GRACE = 500L
        val searchPool = Images.newestFirst(8)
    }
}
