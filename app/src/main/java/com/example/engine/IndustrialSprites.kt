package com.example.engine

/** Hand-authored 16x16 original pixel sprites and material masks. All reside in the existing RGBA atlas. */
internal object IndustrialSprites {
    const val EXPLORER = '\uE020'
    const val RAIDER = '\uE021'
    const val MUTANT = '\uE022'
    const val DRONE = '\uE023'
    const val SCIENTIST = '\uE024'
    const val CONSOLE = '\uE025'
    const val SUPPLIES = '\uE026'
    const val BREAKER = '\uE027'
    const val RESCUE = '\uE028'
    const val MARKET = '\uE029'
    const val TRANSIT = '\uE02A'
    const val PLATE = '\uE02B'
    const val GRATE = '\uE02C'
    const val CRACKED = '\uE02D'
    const val PANEL = '\uE02E'
    const val RUST = '\uE02F'
    const val RIPPLE = '\uE030'
    const val CAUTION = '\uE031'

    private val palette = mapOf(
        'k' to 0x16232B,
        'b' to 0x32444C,
        'g' to 0x5C7177,
        's' to 0x96A9AA,
        'h' to 0xD0DEDA,
        't' to 0x369D9D,
        'c' to 0x8FF4E7,
        'a' to 0xF1CB66,
        'r' to 0x9A5847,
        'u' to 0xC49B79,
        'o' to 0xE88B51,
        'd' to 0x51362D,
        'm' to 0x567C45,
        'n' to 0x91B65F,
        'y' to 0xDBF28E,
        'w' to 0xFFFFFF
    )

    private fun decode(vararg rows: String): IntArray {
        require(rows.size == 16 && rows.all { it.length == 16 })
        return IntArray(256) { i ->
            val symbol = rows[i / 16][i % 16]
            if (symbol == '.') 0 else palette.getValue(symbol) or (0xFF shl 24)
        }
    }

    private val sprites = linkedMapOf(
        EXPLORER to decode(
            ".....kkkkk......",
            "....kshhhhs.....",
            "....ktcccctk....",
            "....kttttttk....",
            ".....sggggs.....",
            "..kksssssssk....",
            ".kkbshhsgggkkk..",
            ".kkbshasccgggk..",
            ".kkhhhhsccgggk..",
            ".kkhhhhsgggggkk.",
            ".kkhhbbbbabggkk.",
            "..kbsbbbbbbkk...",
            "...kssskkggk....",
            "...kssskkggk....",
            "...kggk.kkssk...",
            "...kkkk..kkkk..."
        ),
        RAIDER to decode(
            "................",
            "......rrrrk.....",
            "......uuuuuk....",
            ".....kddaadk....",
            ".....kuuuuu.....",
            "...kkkkkkkkkk...",
            "..kkoooauuurkk..",
            "..kuuooruuuookk.",
            ".kkuurrruuuookk.",
            ".kkuubbbbbboggss",
            "..kuubbbbbbogggg",
            "...krrrrrrrr....",
            "...kbbbkkggg....",
            "...kbbbkkggg....",
            "...kkkk.kkkkk...",
            "...kkkk..kkkk..."
        ),
        MUTANT to decode(
            "................",
            ".....kkk........",
            "....kkhhhk......",
            "..kkmnnnnnk.....",
            ".kkmmnyyyykk....",
            "kkmmmnnkkkkkk...",
            "kknnnmmmmmmkkkk.",
            "kknnnmmmmmmnnnm.",
            "kknnnommommnnnm.",
            "kgggnmmmmmymmmmk",
            ".gggmmmmmmmmmmmk",
            "...kkmmmmmkknnn.",
            "...kmmkkmmm.nnn.",
            "..kkmm.kmmm.....",
            "..kggggkkkkkk...",
            ".......kkkkkk..."
        ),
        DRONE to decode(
            "................",
            "................",
            "......kkkk......",
            ".....kbbbb......",
            ".kk..bhhhhb..kk.",
            ".gggbbhhhhbbsss.",
            "kgggbbbbbbbbsssk",
            "kgggbdoooodbsssk",
            ".kkkkddddddkkkk.",
            "...kkbbbbbbkk...",
            "...kkkkcckkkk...",
            "...kkkkkkk.kk...",
            "...a........a...",
            "................",
            "................",
            "................"
        ),
        SCIENTIST to decode(
            "................",
            "......kkkk......",
            "......bbbb......",
            ".....kcccck.....",
            ".....kuuuu......",
            "....kkkkkkk.....",
            "...khhhkkhhhk...",
            "..kshhhhhhhhs...",
            "..kshhshhsths...",
            "..kshhshhsshsk..",
            "..kshhshhsshsk..",
            "..kkhhshhhhhk...",
            "...khhhkkhhh....",
            "...kbbbkkbbk....",
            "....bbb.kbb.....",
            "....kkk..kkk...."
        ),
        CONSOLE to decode(
            "................",
            "......kkkkkk....",
            ".....kssssssk...",
            "....ksbbbbbskk..",
            "...ksbccccbbsk..",
            "..kssbbbbbbskk..",
            "..kssbbtttskbk..",
            "..kssssssskbbk..",
            "..kkkkkkkkkbbk..",
            ".kkgggggggkbbk..",
            ".kkgkaakggkbbk..",
            ".kkgkkkkggkbbk..",
            ".kkgggggggkbk...",
            "..kgsssssgkkk...",
            "...kkkkkkkkk....",
            "................"
        ),
        SUPPLIES to decode(
            "................",
            ".....kk.........",
            "...kkssskk......",
            "..ksssssssssk...",
            ".kksssssssssskk.",
            ".kgkksssssskkbk.",
            ".kgugkkksskkbbk.",
            ".kguuuugkkkbbbk.",
            ".kgguuuugkbbbbk.",
            ".kgggaaugkbbbbk.",
            ".kghgkkggkbbbbk.",
            ".kkggggggkbbbkk.",
            "..kkkggghkbkkk..",
            ".....kkkgkkk....",
            "........kk......",
            "................"
        ),
        BREAKER to decode(
            "................",
            ".....kkkkkk.....",
            "....kkkkkkkk....",
            "....ksssssskk...",
            "...kksbaabskk...",
            "...kksbaabskk...",
            "...kkscbbbskk...",
            "...kkssggsskk...",
            "...kkkooookkk...",
            "...kkkkggkkkk...",
            "...kkkkggkkkk...",
            "...kkkkggkkkk...",
            "...kkbbbbbbkk...",
            "...kkbbbbbbkk...",
            "....gggggggg....",
            "................"
        ),
        RESCUE to decode(
            "................",
            "......kkkk......",
            ".....kkhhkk.....",
            "...ykkkhhkkky...",
            "....kmyyyymk....",
            "..n.kmyyyym..n..",
            ".....kksskk.....",
            ".....kksskk.....",
            ".....kbbbbk.....",
            "......bbbb......",
            "......kssk......",
            ".....kksskk.....",
            "....kkkkkkkk....",
            "...kggaaaaggk...",
            "...kggggggggk...",
            "................"
        ),
        MARKET to decode(
            "................",
            "................",
            "..kkkkkkkkkkkk..",
            ".krrrrrrrrrrrkk.",
            "krrrrrrrrrrrrrkk",
            "kuuaauuuaauuuauk",
            ".uuaauuuaauuuau.",
            ".kkbsssbbttbbk..",
            ".kkbsssbbttbbk..",
            ".khhhhhhhhhhhh..",
            ".kgggggggggggg..",
            ".kggbbbaabbbgg..",
            ".kggbbbbbbbbgg..",
            ".kgggggggggggg..",
            "................",
            "................"
        ),
        TRANSIT to decode(
            "................",
            "...kkkkkkkkkk...",
            "..kkggggggggkk..",
            ".kksggccccggskk.",
            ".kksssssssssskk.",
            ".kgggsssssssssk.",
            ".kggg......sssk.",
            ".kgag......sask.",
            ".kgag......sask.",
            ".kggg......sssk.",
            ".kgag......sask.",
            ".kgag......sask.",
            ".kggg......sssk.",
            ".kggg.aaaa.sssk.",
            ".kkkkbbbbbbkkkk.",
            "................"
        ),
        PLATE to decode(
            "................",
            "................",
            "..w..........w..",
            "................",
            "................",
            "................",
            "................",
            "...wwwwwwwwww...",
            ".....w..w..w....",
            "................",
            "................",
            "................",
            "................",
            "..w..........w..",
            "................",
            "................"
        ),
        GRATE to decode(
            "................",
            "................",
            "................",
            "..wwwwwwwwwwww..",
            "...w..w..w..w...",
            "...w..w..w..w...",
            "...w..w..w..w...",
            "...w..w..w..w...",
            "...w..w..w..w...",
            "...w..w..w..w...",
            "...w..w..w..w...",
            "...w..w..w..w...",
            "..wwwwwwwwwwww..",
            "................",
            "................",
            "................"
        ),
        CRACKED to decode(
            "................",
            "................",
            "............w...",
            "................",
            "................",
            "w..........wwww.",
            ".ww......ww.....",
            "...ww..ww.......",
            ".....ww.........",
            ".......w........",
            ".......w........",
            "........w.......",
            "...w....w.......",
            ".........ww.....",
            "...........ww...",
            ".............ww."
        ),
        PANEL to decode(
            "................",
            ".wwwwwwwwwwwwww.",
            ".w............w.",
            ".w.w........w.w.",
            ".w............w.",
            ".w............w.",
            ".w............w.",
            ".w............w.",
            ".w............w.",
            ".w............w.",
            ".w.wwwwwwwwww.w.",
            ".w............w.",
            ".w............w.",
            ".w............w.",
            ".wwwwwwwwwwwwww.",
            "................"
        ),
        RUST to decode(
            "................",
            "................",
            "...w............",
            "...w............",
            ".w.w............",
            "...w.......w....",
            "...w.......w....",
            "...w...w...w....",
            "...w.......w....",
            "...ww......w....",
            "...w.w.....w....",
            "...w.......w....",
            "...w.......w....",
            "...w.......w.w..",
            "...........w....",
            "................"
        ),
        RIPPLE to decode(
            "................",
            "................",
            "................",
            ".w..............",
            "...wwwww........",
            "........wwwww...",
            "................",
            "................",
            ".............w..",
            "......wwwww.....",
            ".wwwww..........",
            "................",
            "................",
            "...........wwww.",
            "................",
            "................"
        ),
        CAUTION to decode(
            "www....www....ww",
            "ww....www....www",
            "w....www....www.",
            ".............w..",
            "................",
            "..w.............",
            ".ww............w",
            "www...........ww",
            "ww...........www",
            "w............ww.",
            ".............w..",
            "................",
            "..w.............",
            ".www....www....w",
            "www....www....ww",
            "ww....www....www"
        )
    )

    val codes: List<Char> = sprites.keys.toList()
    fun pixels(char: Char): IntArray? = sprites[char]

    fun enemyGlyph(id: String, ally: Boolean): Char = when {
        ally -> SCIENTIST
        id.contains("drone", ignoreCase = true) -> DRONE
        id.contains("mutant", ignoreCase = true) -> MUTANT
        else -> RAIDER
    }
}
