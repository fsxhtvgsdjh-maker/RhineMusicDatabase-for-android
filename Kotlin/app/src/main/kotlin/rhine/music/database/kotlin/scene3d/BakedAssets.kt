package rhine.music.database.kotlin.scene3d

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class PartMeta(
    val name: String,
    val start: Int,
    val count: Int,
    val closed: Boolean,
    val doubleSided: Boolean,
    val colorR: Float,
    val colorG: Float,
    val colorB: Float,
    val alpha: Float,
    val roughness: Float,
    val metalness: Float,
    val transmission: Float,
    val thickness: Float,
    val ior: Float,
)

class BakedAssets(
    val vertices: ByteBuffer,
    val indices: ByteBuffer,
    val parts: List<PartMeta>,
    val surfaceAtlasMipBytes: List<Pair<Int, ByteArray>>,
    val lightBytes: ByteArray,
    val lightFieldSize: Int,
    val normalBytes: ByteArray,
    val normalRgba8: Boolean,
    val slotCount: Int,
) {
    companion object {
        private val HIDDEN_PARTS = setOf(
            "Internal_Ceramic",
            "Optical_Edges",
            "Subsurface_Optics",
            "Optical_Film_Edge",
            "Amber_Optical_Inlay",
            "Champagne_Index",
            "Printed_Label",
        )

        fun srgbHexToLinear(hex: Int): Triple<Float, Float, Float> {
            fun ch(v: Int): Float {
                val c = v / 255.0
                return (if (c < 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)).toFloat()
            }
            return Triple(
                ch((hex shr 16) and 0xFF),
                ch((hex shr 8) and 0xFF),
                ch(hex and 0xFF),
            )
        }

        fun load(assets: AssetManager): BakedAssets {
            val vertBytes = assets.open("archive-cassette.bin").use { it.readBytes() }
            val vertBuf = ByteBuffer.allocateDirect(vertBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            vertBuf.put(vertBytes).position(0)

            val idxBytes = assets.open("archive-cassette-indices.bin").use { it.readBytes() }
            val idxBuf = ByteBuffer.allocateDirect(idxBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            idxBuf.put(idxBytes).position(0)

            val cassetteJson = JSONObject(assets.open("archive-cassette.json").bufferedReader().use { it.readText() })
            val meshesArray = cassetteJson.getJSONArray("meshes")
            val parts = mutableListOf<PartMeta>()
            for (i in 0 until meshesArray.length()) {
                val entry = meshesArray.getJSONObject(i)
                val name = entry.getString("name")
                if (name in HIDDEN_PARTS || name == "Carbon_Ink") continue
                val mat = entry.getJSONObject("material")
                val pbr = mat.optJSONObject("pbrMetallicRoughness")
                val baseColor = pbr?.optJSONArray("baseColorFactor")
                val ext = mat.optJSONObject("extensions")
                val transmission = ext?.optJSONObject("KHR_materials_transmission")?.optDouble("transmissionFactor", 0.0)?.toFloat() ?: 0f
                val ior = ext?.optJSONObject("KHR_materials_ior")?.optDouble("ior", 1.5)?.toFloat() ?: 1.5f
                val closed = entry.optBoolean("closed", false)
                val doubleSided = !(closed && transmission <= 0f) && mat.optBoolean("doubleSided", false)
                parts += PartMeta(
                    name = name,
                    start = entry.getInt("start"),
                    count = entry.getInt("count"),
                    closed = closed,
                    doubleSided = doubleSided,
                    colorR = baseColor?.optDouble(0, 1.0)?.toFloat() ?: 1f,
                    colorG = baseColor?.optDouble(1, 1.0)?.toFloat() ?: 1f,
                    colorB = baseColor?.optDouble(2, 1.0)?.toFloat() ?: 1f,
                    alpha = baseColor?.optDouble(3, 1.0)?.toFloat() ?: 1f,
                    roughness = pbr?.optDouble("roughnessFactor", 1.0)?.toFloat() ?: 1f,
                    metalness = pbr?.optDouble("metallicFactor", 0.0)?.toFloat() ?: 0f,
                    transmission = transmission,
                    thickness = ext?.optJSONObject("KHR_materials_volume")?.optDouble("thicknessFactor", 0.0)?.toFloat() ?: 0f,
                    ior = ior,
                )
            }

            // 1024^2 RGBA8 mip chain
            val surfaceAll = assets.open("archive-baked-surface.bin").use { it.readBytes() }
            val mips = mutableListOf<Pair<Int, ByteArray>>()
            var offset = 0
            var size = 1024
            while (true) {
                val byteCount = size * size * 4
                require(offset + byteCount <= surfaceAll.size) {
                    "Truncated surface mip chain at size=$size"
                }
                mips += size to surfaceAll.copyOfRange(offset, offset + byteCount)
                offset += byteCount
                if (size == 1) break
                size = maxOf(1, size / 2)
            }

            // 24-slice 6-face 3D light volume
            val lightBytes = assets.open("archive-baked-light.bin").use { it.readBytes() }
            val texels = lightBytes.size.toDouble() / (24.0 * 6.0 * 4.0)
            val fieldSize = sqrt(texels).roundToInt()
            require(fieldSize >= 8 && fieldSize * fieldSize * 24 * 6 * 4 == lightBytes.size) {
                "Unexpected baked light field size: ${lightBytes.size}"
            }

            val normalBytes = assets.open("archive-baked-normal.bin").use { it.readBytes() }
            val normalRgba8 = normalBytes.size == 128 * 256 * 4

            val slotsJson = JSONObject(assets.open("slots.json").bufferedReader().use { it.readText() })
            val slotCount = slotsJson.optJSONArray("records")?.length() ?: 0

            return BakedAssets(
                vertices = vertBuf,
                indices = idxBuf,
                parts = parts,
                surfaceAtlasMipBytes = mips,
                lightBytes = lightBytes,
                lightFieldSize = fieldSize,
                normalBytes = normalBytes,
                normalRgba8 = normalRgba8,
                slotCount = slotCount,
            )
        }
    }
}
