package dev.retrodesk.keyboard

import android.content.Context

/** Text faces: built-in categories, the ones you add, favorites and recents. */
object Kaomoji {
    class Cat(val id: String, val name: String, val words: String, val list: List<String>)

    val BUILT_IN = listOf(
        Cat("happy", "Happy", "happy smile joy glad yay", listOf("(^_^)", "(^▽^)", "(◕‿◕)", "(｡◕‿◕｡)", "ヽ(・∀・)ﾉ", "(* ^ ω ^)", "(´▽`)", "(≧◡≦)", "(⌒‿⌒)", "＼(￣▽￣)／", "(￣ω￣)", "(ᵔ◡ᵔ)", "☆*:.｡.o(≧▽≦)o.｡.:*☆", "(•‿•)")),
        Cat("love", "Love", "love heart kiss hug like", listOf("(♡‿♡)", "(´• ω •`) ♡", "(❤ω❤)", "(づ￣ ³￣)づ", "(っ˘з(˘⌣˘ )", "♡(｡- ω -)", "(^3^)♪", "(⺣◡⺣)♡*", "(つ≧▽≦)つ", "⊂(・ω・*⊂)", "(*˘︶˘*).｡.:*♡")),
        Cat("sad", "Sad", "sad cry tears upset sorry", listOf("(╥﹏╥)", "(ಥ﹏ಥ)", "(T_T)", "(;_;)", "(´;ω;`)", "(｡•́︿•̀｡)", "(っ˘̩╭╮˘̩)っ", "o(╥﹏╥)o", "(︶︹︺)", "(ノ_<。)", "m(_ _)m")),
        Cat("angry", "Angry", "angry mad rage annoyed", listOf("(╬ಠ益ಠ)", "(ಠ_ಠ)", "(¬_¬)", "ヽ(`Д´)ﾉ", "(＃`Д´)", "(｀皿´＃)", "(ಠ益ಠ)", "ᕙ(⇀‸↼‶)ᕗ", "(눈_눈)", "凸(￣ヘ￣)")),
        Cat("surprised", "Surprised", "surprised shock wow omg", listOf("(⊙_⊙)", "(°ロ°)", "Σ(°△°|||)", "(O_O)", "∑(O_O;)", "w(°ｏ°)w", "(◎_◎;)", "(⊙＿⊙')")),
        Cat("shrug", "Shrug", "shrug dunno confused whatever think", listOf("¯\\_(ツ)_/¯", "┐(￣ヘ￣)┌", "╮(︶▽︶)╭", "ʅ(́◡◝)ʃ", "(・・ ) ?", "(￢_￢)", "(＠_＠)", "(・_・ヾ", "ლ(ಠ益ಠლ)", "(￣～￣;)")),
        Cat("animals", "Animals", "animal cat dog bear bunny fish bird", listOf("ʕ•ᴥ•ʔ", "(=^･ω･^=)", "(^•ﻌ•^)", "(ᵔᴥᵔ)", "U・ᴥ・U", "／(≧ x ≦)＼", "<コ:彡", "><(((º>", "(・Θ・)", "ʕっ•ᴥ•ʔっ", "(•ㅅ•)", "~(=^‥^)ノ")),
        Cat("actions", "Actions", "table flip run dance magic fight", listOf("(╯°□°)╯︵ ┻━┻", "┬─┬ノ( º _ ºノ)", "(ノಠ益ಠ)ノ彡┻━┻", "(☞ﾟヮﾟ)☞", "(•_•) ( •_•)>⌐■-■ (⌐■_■)", "ᕕ( ᐛ )ᕗ", "♪┏(・o･)┛♪", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "(ง'̀-'́)ง", "┏(＾0＾)┛", "(☞ ͡° ͜ʖ ͡°)☞")),
        Cat("greet", "Hello", "hello hi bye wave wink greet", listOf("(^_^)/", "(・ω・)ノ", "(￣▽￣)ノ", "ヾ(＾∇＾)", "(^_-)☆", "(｡•̀ᴗ-)✧", "o/", "(^-^)ゝ", "(*￣▽￣)b")),
        Cat("sleep", "Sleepy", "sleep tired night bored", listOf("(－_－) zzZ", "(∪｡∪)｡｡｡zzZ", "(￣o￣) . z Z", "(x . x) ~~zzZ", "(=_=)", "(~_~;)")),
        Cat("party", "Party", "party celebrate congrats birthday win", listOf("ヽ(^o^)丿", "(ﾉ^ヮ^)ﾉ*:・ﾟ✧", "٩(◕‿◕｡)۶", "(๑˃ᴗ˂)ﻭ", "＼(＾▽＾)／", "(づ｡◕‿‿◕｡)づ", "♪ヽ(・ˇ∀ˇ・ゞ)", "☆(≧∀≦)ﾉ")),
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("kaomoji", Context.MODE_PRIVATE)
    private fun read(ctx: Context, k: String) = prefs(ctx).getString(k, "").orEmpty().split('\n').filter { it.isNotEmpty() }
    private fun write(ctx: Context, k: String, v: List<String>) = prefs(ctx).edit().putString(k, v.joinToString("\n")).apply()

    fun recents(ctx: Context) = read(ctx, "recent")
    fun favorites(ctx: Context) = read(ctx, "fav")
    fun used(ctx: Context, face: String) = write(ctx, "recent", (listOf(face) + (recents(ctx) - face)).take(30))
    fun clearRecents(ctx: Context) = write(ctx, "recent", emptyList())

    /** Returns true if the face is now a favorite. */
    fun toggleFavorite(ctx: Context, face: String): Boolean {
        val f = favorites(ctx)
        write(ctx, "fav", if (face in f) f - face else listOf(face) + f)
        return face !in f
    }

    /** Your own faces, each with the words that find it. */
    fun mine(ctx: Context): List<Pair<String, String>> = read(ctx, "mine").map { it.substringBefore('\t') to it.substringAfter('\t', "") }

    fun add(ctx: Context, face: String, words: String) {
        fun clean(s: String) = s.replace('\n', ' ').replace('\t', ' ').trim()
        val f = clean(face)
        if (f.isEmpty()) return
        write(ctx, "mine", (listOf("$f\t${clean(words)}") + read(ctx, "mine").filter { it.substringBefore('\t') != f }).take(200))
    }

    fun remove(ctx: Context, face: String) = write(ctx, "mine", read(ctx, "mine").filter { it.substringBefore('\t') != face })

    val TABS = listOf("recent" to "Recent", "fav" to "Favorites", "mine" to "Mine") + BUILT_IN.map { it.id to it.name }

    fun list(ctx: Context, tab: String): List<String> = when (tab) {
        "recent" -> recents(ctx)
        "fav" -> favorites(ctx)
        "mine" -> mine(ctx).map { it.first }
        else -> BUILT_IN.firstOrNull { it.id == tab }?.list.orEmpty()
    }

    fun search(ctx: Context, query: String): List<String> {
        val terms = query.lowercase().split(' ').filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()
        fun hit(words: String) = terms.all { t -> words.lowercase().split(' ').any { it.startsWith(t) } }
        val own = mine(ctx).filter { hit(it.second) || query in it.first }.map { it.first }
        return (own + BUILT_IN.filter { hit(it.words + " " + it.name) }.flatMap { it.list }).distinct()
    }
}
