package rhine.music.database.kotlin.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager

/**
 * USB DAC 设备发现与能力描述。
 *
 * 这里只负责「找到外接 USB 声卡并读出它自报的采样率 / 位深」，真正的直通由
 * [RhineMediaService] 用 AudioCapabilities + AudioTrack.setPreferredDevice 完成。
 *
 * 注意：这条路径仍经过 Android 的 AudioTrack。采样率与 DAC 原生率一致时 AudioFlinger
 * 不再重采样，但系统仍可能插入音量/混音处理；真正的 bit-perfect 需要 UAC 等时传输直连，
 * 公开 Android API 不提供该能力。
 */
object UsbDacOutput {

    data class Dac(
        val device: AudioDeviceInfo,
        val name: String,
        val sampleRates: IntArray,
        val encodings: IntArray,
        val maxChannels: Int,
    ) {
        /** 设备自报的最高采样率；空列表表示驱动没上报，按未知处理。 */
        val maxSampleRate: Int get() = sampleRates.maxOrNull() ?: 0

        override fun equals(other: Any?): Boolean =
            other is Dac && other.device.id == device.id

        override fun hashCode(): Int = device.id
    }

    private val USB_TYPES = intArrayOf(
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
    )

    fun isUsbOutput(device: AudioDeviceInfo): Boolean =
        device.isSink && device.type in USB_TYPES

    /** 找当前连着的外接 USB 输出设备；多个时取自报采样率最高的那个。 */
    fun find(context: Context): Dac? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val devices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return null
        return devices
            .filter { it.type in USB_TYPES }
            .map { device ->
                Dac(
                    device = device,
                    name = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB 音频设备",
                    sampleRates = runCatching { device.sampleRates }.getOrNull() ?: IntArray(0),
                    encodings = runCatching { device.encodings }.getOrNull() ?: IntArray(0),
                    maxChannels = runCatching { device.channelCounts.maxOrNull() ?: 2 }.getOrDefault(2),
                )
            }
            // TYPE_USB_DEVICE 是纯声卡/小尾巴，优先于带麦的 USB 耳麦。
            .sortedWith(compareBy({ USB_TYPES.indexOf(it.device.type) }, { -it.maxSampleRate }))
            .firstOrNull()
    }

    /** 设置页展示：设备名 + 自报采样率 + 位深。 */
    fun describe(dac: Dac?): String {
        if (dac == null) return "未检测到 USB DAC"
        val rates = if (dac.sampleRates.isEmpty()) {
            "采样率未上报"
        } else {
            dac.sampleRates.sorted().joinToString("/") { rateLabel(it) }
        }
        val depths = dac.encodings.toList().mapNotNull { depthLabel(it) }.distinct()
        val depth = if (depths.isEmpty()) "位深未上报" else depths.joinToString("/")
        return "${dac.name} · $rates · $depth"
    }

    /** 实际协商出来的 AudioTrack 格式（每首歌可能不同）。 */
    fun trackLabel(sampleRate: Int, encoding: Int): String =
        "${rateLabel(sampleRate)} · ${depthLabel(encoding) ?: "未知位深"}"

    private fun rateLabel(hz: Int): String =
        if (hz % 1000 == 0) "${hz / 1000}kHz" else String.format("%.1fkHz", hz / 1000.0)

    private fun depthLabel(encoding: Int): String? = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "16bit"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24bit"
        AudioFormat.ENCODING_PCM_32BIT -> "32bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "32bit float"
        else -> null
    }
}
