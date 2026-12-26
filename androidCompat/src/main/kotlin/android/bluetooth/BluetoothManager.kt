package android.bluetooth

/**
 * Desktop-реализация android.bluetooth.BluetoothManager — точка доступа к адаптеру
 * (`getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager`).
 *
 * Из общего кода используется только [adapter] (BluetoothDuelManager, DurakBtMultiHub).
 * Адаптер не-null, пока у машины есть не-loopback сетевой интерфейс.
 */
class BluetoothManager {
    /** Адаптер Bluetooth LAN-эмуляции или null, если сети нет. */
    @get:JvmName("adapterProp")
    val adapter: BluetoothAdapter?
        get() = BluetoothAdapter.getDefaultAdapter()

    fun getAdapter(): BluetoothAdapter? = adapter
}
