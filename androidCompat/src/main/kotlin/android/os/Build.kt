package android.os

/**
 * Desktop-реализация android.os.Build.
 *
 * SDK_INT равен 34 (Android 14): общий код пойдёт по «современным» веткам, а классы, которые
 * в этих ветках нужны (VibratorManager и т.п.), тоже есть в модуле совместимости.
 * Ветки с чисто телефонными возможностями (SAF-разрешения, JobScheduler-ограничения)
 * в общий код не попадают — они остаются в androidMain.
 */
object Build {
    const val ID: String = "desktop"
    const val DISPLAY: String = "Baka Backer Desktop"
    const val PRODUCT: String = "desktop"
    const val DEVICE: String = "desktop"
    const val BOARD: String = "desktop"
    const val HARDWARE: String = "desktop"
    const val FINGERPRINT: String = "desktop/baka/backer:14/DESKTOP/1:user/release-keys"
    val MODEL: String = (System.getProperty("os.name") ?: "Desktop") + " " + (System.getProperty("os.arch") ?: "")
    val MANUFACTURER: String = if ((System.getProperty("os.name") ?: "").lowercase().startsWith("windows")) "Microsoft" else "OpenJDK"

    object VERSION {
        const val CODENAME: String = "REL"
        const val RELEASE: String = "14"
        const val SDK: Int = 34
        const val SDK_INT: Int = SDK
        const val SECURITY_PATCH: String = "2026-01-01"
        const val BASE_OS: String = "14"
        val INCREMENTAL: String = "desktop"
    }

    object VERSION_CODES {
        const val BASE = 1
        const val BASE_1_1 = 2
        const val CUPCAKE = 3
        const val CUR_DEVELOPMENT = 10000
        const val DONUT = 4
        const val ECLAIR = 5
        const val ECLAIR_0_1 = 6
        const val ECLAIR_MR1 = 7
        const val FROYO = 8
        const val GINGERBREAD = 9
        const val GINGERBREAD_MR1 = 10
        const val HONEYCOMB = 11
        const val HONEYCOMB_MR1 = 12
        const val HONEYCOMB_MR2 = 13
        const val ICE_CREAM_SANDWICH = 14
        const val ICE_CREAM_SANDWICH_MR1 = 15
        const val JELLY_BEAN = 16
        const val JELLY_BEAN_MR1 = 17
        const val JELLY_BEAN_MR2 = 18
        const val KITKAT = 19
        const val KITKAT_WATCH = 20
        const val LOLLIPOP = 21
        const val LOLLIPOP_MR1 = 22
        const val M = 23
        const val N = 24
        const val N_MR1 = 25
        const val O = 26
        const val O_MR1 = 27
        const val P = 28
        const val Q = 29
        const val R = 30
        const val S = 31
        const val S_V2 = 32
        const val TIRAMISU = 33
        const val UPSIDE_DOWN_CAKE = 34
        const val VANILLA_ICE_CREAM = 35
        const val BAKLAVA = 36
    }
}
