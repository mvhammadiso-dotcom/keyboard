package uz.mros.keyboard

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import kotlin.random.Random

/**
 * Tugma ovozlari to'plami (mexanik, thock, yozuv mashinkasi, pufakcha).
 * Ovozlar bir marta sintez qilinib keshga WAV bo'lib yoziladi va SoundPool orqali kechikishsiz chalinadi.
 * Faqat bitta (fon) oqimdan chaqiring.
 */
class KeySounds(context: Context) {

    private val app = context.applicationContext
    private var pool: SoundPool? = null
    private var loadedPack = -1
    /** tur -> SoundPool id'lari (variantlar) */
    private val ids = HashMap<Int, IntArray>()
    private val ready = HashSet<Int>()
    private val rnd = Random(System.nanoTime())

    /** Paketni oldindan tayyorlash (sozlama o'zgarganda) — birinchi bosishda jim qolmasin */
    fun prepare(pack: Int) {
        if (pack <= 0) {
            release()
            return
        }
        if (pack == loadedPack && pool != null) return
        release()
        val p = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(ready) { ready.add(id) } }
        pool = p
        loadedPack = pack
        val dir = File(app.cacheDir, "keysounds")
        dir.mkdirs()
        for (kind in 0..3) {
            val n = KeySynth.variants(kind)
            ids[kind] = IntArray(n) { v ->
                val f = File(dir, "p${pack}_k${kind}_v${v}_$VERSION.wav")
                try {
                    if (!f.exists() || f.length() < 100) f.writeBytes(KeySynth.wav(KeySynth.render(pack, kind, v)))
                    p.load(f.path, 1)
                } catch (_: Exception) {
                    0
                }
            }
        }
    }

    /** [vol] 0..1 */
    fun play(pack: Int, type: KeyType, vol: Float) {
        if (pack != loadedPack || pool == null) prepare(pack)
        val p = pool ?: return
        val kind = when (type) {
            KeyType.SPACE -> KeySynth.KIND_SPACE
            KeyType.BACKSPACE -> KeySynth.KIND_BACK
            KeyType.ENTER -> KeySynth.KIND_ENTER
            else -> KeySynth.KIND_KEY
        }
        val arr = ids[kind] ?: return
        val id = arr[rnd.nextInt(arr.size)]
        if (id == 0 || !synchronized(ready) { id in ready }) return
        // oddiy tugmalarda balandlik biroz o'zgaradi — jonli eshitiladi
        val rate = if (kind == KeySynth.KIND_KEY) 0.97f + rnd.nextFloat() * 0.06f else 1f
        try {
            p.play(id, vol, vol, 1, 0, rate)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            pool?.release()
        } catch (_: Exception) {
        }
        pool = null
        loadedPack = -1
        ids.clear()
        synchronized(ready) { ready.clear() }
    }

    companion object {
        /** Sintez o'zgarsa — oshiring (eski kesh fayllari ishlatilmaydi) */
        private const val VERSION = 1
    }
}
