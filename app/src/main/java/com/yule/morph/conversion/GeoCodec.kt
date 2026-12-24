package com.yule.morph.conversion

import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

object GeoCodec {
    data class Coord(val lon: Double, val lat: Double, val alt: Double? = null)
    data class GeoFeature(val name: String, val kind: String, val points: List<Coord>)

    fun convert(source: SourceFormat, targetToken: String, input: String): String {
        val features = when (source) {
            SourceFormat.GEOJSON -> parseGeoJson(input)
            SourceFormat.KML -> parseKml(input)
            SourceFormat.GPX -> parseGpx(input)
            else -> throw IllegalArgumentException("不支持的地理数据格式：$source")
        }
        if (features.isEmpty()) throw IllegalArgumentException("未从地理文件中解析到坐标要素（支持点、线、面、轨迹）")
        return when (targetToken.lowercase()) {
            "geojson" -> toGeoJson(features)
            "kml" -> toKml(features)
            "gpx" -> toGpx(features)
            "csv" -> toCsv(features)
            else -> throw IllegalArgumentException("不支持的地理输出目标：$targetToken")
        }
    }

    // ---------------------------------------------------------------------
    // Parsers
    // ---------------------------------------------------------------------

    private fun parseCoordText(raw: String): List<Coord> {
        val out = mutableListOf<Coord>()
        for (tuple in raw.trim().split(Regex("\\s+"))) {
            val parts = tuple.split(',')
            if (parts.size < 2) continue
            val lon = parts[0].trim().toDoubleOrNull() ?: continue
            val lat = parts[1].trim().toDoubleOrNull() ?: continue
            val alt = parts.getOrNull(2)?.trim()?.toDoubleOrNull()
            out.add(Coord(lon, lat, alt))
        }
        return out
    }

    private fun parseXmlSafe(text: String): Element {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        val doc = builder.parse(InputSource(StringReader(text)))
        return doc.documentElement
    }

    private fun localName(node: Node): String = (node.localName ?: node.nodeName).substringAfter(':')

    private fun descendantByLocal(el: Element, name: String): Element? {
        val list = el.getElementsByTagName("*")
        for (i in 0 until list.length) {
            val item = list.item(i) as? Element ?: continue
            if (localName(item) == name) return item
        }
        return null
    }

    private fun directChildrenByLocal(el: Element, name: String): List<Element> {
        val out = mutableListOf<Element>()
        val nodes = el.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && localName(n) == name) out.add(n as Element)
        }
        return out
    }

    private fun textOf(el: Element?): String = el?.textContent?.trim().orEmpty()

    private fun parseKml(text: String): List<GeoFeature> {
        val root = parseXmlSafe(text)
        val placemarks = root.getElementsByTagName("*").let { all ->
            (0 until all.length).mapNotNull { all.item(it) as? Element }.filter { localName(it) == "Placemark" }
        }
        val out = mutableListOf<GeoFeature>()
        for (pm in placemarks) {
            val name = textOf(descendantByLocal(pm, "name"))
            val geometries = directChildrenByLocal(pm, "Point") +
                directChildrenByLocal(pm, "LineString") +
                directChildrenByLocal(pm, "Polygon") +
                directChildrenByLocal(pm, "MultiGeometry")
            for (g in geometries) {
                val gName = localName(g)
                when (gName) {
                    "Point" -> {
                        val pts = parseCoordText(textOf(descendantByLocal(g, "coordinates")))
                        if (pts.isNotEmpty()) out.add(GeoFeature(name, "point", pts.take(1)))
                    }
                    "LineString" -> {
                        val pts = parseCoordText(textOf(descendantByLocal(g, "coordinates")))
                        if (pts.size >= 2) out.add(GeoFeature(name, "line", pts))
                    }
                    "Polygon" -> {
                        val outer = directChildrenByLocal(g, "outerBoundaryIs").firstOrNull() ?: g
                        val pts = parseCoordText(textOf(descendantByLocal(outer, "coordinates")))
                        if (pts.size >= 3) out.add(GeoFeature(name, "polygon", ensureClosed(pts)))
                    }
                    "MultiGeometry" -> {
                        for (sub in directChildrenByLocal(g, "LineString")) {
                            val pts = parseCoordText(textOf(descendantByLocal(sub, "coordinates")))
                            if (pts.size >= 2) out.add(GeoFeature(name, "line", pts))
                        }
                    }
                }
            }
        }
        return out
    }

    private fun parseGpx(text: String): List<GeoFeature> {
        val root = parseXmlSafe(text)
        val all = root.getElementsByTagName("*")
        val out = mutableListOf<GeoFeature>()
        val wpts = (0 until all.length).mapNotNull { all.item(it) as? Element }.filter { localName(it) == "wpt" }
        for (w in wpts) {
            val lon = w.getAttribute("lon")?.toDoubleOrNull() ?: continue
            val lat = w.getAttribute("lat")?.toDoubleOrNull() ?: continue
            val alt = textOf(descendantByLocal(w, "ele")).toDoubleOrNull()
            val name = textOf(descendantByLocal(w, "name"))
            out.add(GeoFeature(name.ifBlank { "航点" }, "point", listOf(Coord(lon, lat, alt))))
        }
        val segs = (0 until all.length).mapNotNull { all.item(it) as? Element }.filter { localName(it) == "trkseg" }
        for (s in segs) {
            val pts = directChildrenByLocal(s, "trkpt").mapNotNull { p ->
                val lon = p.getAttribute("lon")?.toDoubleOrNull() ?: return@mapNotNull null
                val lat = p.getAttribute("lat")?.toDoubleOrNull() ?: return@mapNotNull null
                Coord(lon, lat, textOf(descendantByLocal(p, "ele")).toDoubleOrNull())
            }
            if (pts.isNotEmpty()) {
                val parentName = parentTagText(s, "name") ?: "轨迹 ${out.size + 1}"
                out.add(GeoFeature(parentName, if (pts.size == 1) "point" else "line", pts))
            }
        }
        val rtes = (0 until all.length).mapNotNull { all.item(it) as? Element }.filter { localName(it) == "rte" }
        for (r in rtes) {
            val pts = directChildrenByLocal(r, "rtept").mapNotNull { p ->
                val lon = p.getAttribute("lon")?.toDoubleOrNull() ?: return@mapNotNull null
                val lat = p.getAttribute("lat")?.toDoubleOrNull() ?: return@mapNotNull null
                Coord(lon, lat, null)
            }
            if (pts.size >= 2) out.add(GeoFeature(textOf(directChildrenByLocal(r, "name").firstOrNull()).ifBlank { "路线" }, "line", pts))
        }
        return out
    }

    private fun parentTagText(el: Element, tag: String): String? {
        var p = el.parentNode
        while (p is Element) {
            if (localName(p) in setOf("trk", "rte")) {
                val name = textOf(directChildrenByLocal(p, tag).firstOrNull())
                if (name.isNotBlank()) return name
            }
            p = p.parentNode
        }
        return null
    }

    private fun ensureClosed(pts: List<Coord>): List<Coord> {
        if (pts.size < 3) return pts
        val first = pts.first()
        val last = pts.last()
        return if (first.lon == last.lon && first.lat == last.lat) pts else pts + first
    }

    private fun parseCoordArray(arr: JsonArray): Coord? {
        if (arr.size < 2) return null
        val lon = arr[0].jsonPrimitive.doubleOrNull ?: return null
        val lat = arr[1].jsonPrimitive.doubleOrNull ?: return null
        val alt = arr.getOrNull(2)?.jsonPrimitive?.doubleOrNull
        return Coord(lon, lat, alt)
    }

    private fun parseGeoJson(text: String): List<GeoFeature> {
        val element = runCatching { Json.parseToJsonElement(text) }.getOrElse {
            throw IllegalArgumentException("GeoJSON 解析失败：不是有效的 JSON")
        }
        val out = mutableListOf<GeoFeature>()
        when (element) {
            is JsonObject -> {
                val type = element["type"]?.jsonPrimitive?.content.orEmpty()
                when (type) {
                    "FeatureCollection" -> {
                        val features = element["features"] as? JsonArray ?: JsonArray(emptyList())
                        for (f in features) {
                            val obj = f as? JsonObject ?: continue
                            val props = obj["properties"] as? JsonObject
                            val name = props?.get("name")?.jsonPrimitive?.content.orEmpty()
                            val geom = obj["geometry"] as? JsonObject ?: continue
                            appendGeometry(out, geom, name)
                        }
                    }
                    "Feature" -> {
                        val props = element["properties"] as? JsonObject
                        val name = props?.get("name")?.jsonPrimitive?.content.orEmpty()
                        (element["geometry"] as? JsonObject)?.let { appendGeometry(out, it, name) }
                    }
                    else -> appendGeometry(out, element, "")
                }
            }
            else -> throw IllegalArgumentException("GeoJSON 顶层需要是对象")
        }
        return out
    }

    private fun appendGeometry(out: MutableList<GeoFeature>, geom: JsonObject, name: String) {
        val type = geom["type"]?.jsonPrimitive?.content.orEmpty()
        val coords = geom["coordinates"] as? JsonArray ?: return
        val label = name.ifBlank { type }
        when (type) {
            "Point" -> parseCoordArray(coords)?.let { out.add(GeoFeature(label, "point", listOf(it))) }
            "MultiPoint" -> {
                val pts = coords.mapNotNull { (it as? JsonArray)?.let(::parseCoordArray) }
                if (pts.isNotEmpty()) out.add(GeoFeature(label, "line", pts))
            }
            "LineString" -> {
                val pts = coords.mapNotNull { (it as? JsonArray)?.let(::parseCoordArray) }
                if (pts.size >= 2) out.add(GeoFeature(label, "line", pts))
            }
            "MultiLineString" -> {
                for (line in coords) {
                    val pts = (line as? JsonArray)?.mapNotNull { (it as? JsonArray)?.let(::parseCoordArray) }.orEmpty()
                    if (pts.size >= 2) out.add(GeoFeature(label, "line", pts))
                }
            }
            "Polygon" -> {
                val ring = coords.firstOrNull() as? JsonArray ?: return
                val pts = ring.mapNotNull { (it as? JsonArray)?.let(::parseCoordArray) }
                if (pts.size >= 3) out.add(GeoFeature(label, "polygon", ensureClosed(pts)))
            }
            "MultiPolygon" -> {
                for (poly in coords) {
                    val ring = (poly as? JsonArray)?.firstOrNull() as? JsonArray ?: continue
                    val pts = ring.mapNotNull { (it as? JsonArray)?.let(::parseCoordArray) }
                    if (pts.size >= 3) out.add(GeoFeature(label, "polygon", ensureClosed(pts)))
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Serializers
    // ---------------------------------------------------------------------

    private fun coordArray(c: Coord): JsonArray = buildJsonArray {
        add(JsonPrimitive(c.lon))
        add(JsonPrimitive(c.lat))
        c.alt?.let { add(JsonPrimitive(it)) }
    }

    fun toGeoJson(features: List<GeoFeature>): String {
        val root = buildJsonObject {
            put("type", JsonPrimitive("FeatureCollection"))
            put("features", buildJsonArray {
                for (f in features) {
                    add(buildJsonObject {
                        put("type", JsonPrimitive("Feature"))
                        put("properties", buildJsonObject { put("name", JsonPrimitive(f.name)) })
                        put("geometry", buildJsonObject {
                            when (f.kind) {
                                "point" -> {
                                    put("type", JsonPrimitive("Point"))
                                    put("coordinates", coordArray(f.points.first()))
                                }
                                "polygon" -> {
                                    put("type", JsonPrimitive("Polygon"))
                                    put("coordinates", buildJsonArray { add(buildJsonArray { f.points.forEach { add(coordArray(it)) } }) })
                                }
                                else -> {
                                    put("type", JsonPrimitive("LineString"))
                                    put("coordinates", buildJsonArray { f.points.forEach { add(coordArray(it)) } })
                                }
                            }
                        })
                    })
                }
            })
        }
        return root.toString() + "\n"
    }

    private fun coordTuples(points: List<Coord>): String = points.joinToString(" ") { c ->
        listOfNotNull(c.lon.toString(), c.lat.toString(), c.alt?.toString()).joinToString(",")
    }

    fun toKml(features: List<GeoFeature>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>\n")
        for (f in features) {
            sb.append("  <Placemark><name>${OfficeTextCodec.escapeXml(f.name)}</name>")
            when (f.kind) {
                "point" -> sb.append("<Point><coordinates>${coordTuples(f.points.take(1))}</coordinates></Point>")
                "polygon" -> sb.append("<Polygon><outerBoundaryIs><LinearRing><coordinates>${coordTuples(ensureClosed(f.points))}</coordinates></LinearRing></outerBoundaryIs></Polygon>")
                else -> sb.append("<LineString><coordinates>${coordTuples(f.points)}</coordinates></LineString>")
            }
            sb.append("</Placemark>\n")
        }
        sb.append("</Document></kml>\n")
        return sb.toString()
    }

    fun toGpx(features: List<GeoFeature>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Morph\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        for (f in features) {
            if (f.kind == "point") {
                for (c in f.points.take(1)) {
                    sb.append("  <wpt lat=\"${c.lat}\" lon=\"${c.lon}\">")
                    c.alt?.let { sb.append("<ele>$it</ele>") }
                    sb.append("<name>${OfficeTextCodec.escapeXml(f.name)}</name></wpt>\n")
                }
            }
        }
        val tracks = features.filter { it.kind != "point" }
        if (tracks.isNotEmpty()) {
            sb.append("  <trk><name>轨迹</name><trkseg>\n")
            for (t in tracks) {
                for (c in t.points) {
                    sb.append("    <trkpt lat=\"${c.lat}\" lon=\"${c.lon}\">")
                    c.alt?.let { sb.append("<ele>$it</ele>") }
                    sb.append("</trkpt>\n")
                }
            }
            sb.append("  </trkseg></trk>\n")
        }
        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun toCsv(features: List<GeoFeature>): String {
        val sb = StringBuilder("名称,类型,序号,经度,纬度,高程\n")
        for (f in features) {
            f.points.forEachIndexed { idx, c ->
                sb.append(
                    listOf(f.name, f.kind, (idx + 1).toString(), c.lon.toString(), c.lat.toString(), (c.alt ?: "").toString())
                        .joinToString(",") { OfficeTextCodec.escapeCsvCell(it) }
                ).append('\n')
            }
        }
        return sb.toString()
    }
}
