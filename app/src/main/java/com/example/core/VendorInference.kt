package com.example.core

data class VendorGuess(
    val brand: String? = null,
    val deviceType: String? = null,
    val os: String? = null,
    val source: String = ""
)

data class DiscoveryHints(
    val mdns: String? = null,
    val ssdp: String? = null,
    val nbns: String? = null,
    val ssdpLocation: String? = null
) {
    fun first(): String? = listOfNotNull(mdns, ssdp, nbns).firstOrNull { it.isNotBlank() }
}

object VendorInference {
    private data class Rule(
        val pattern: Regex,
        val brand: String?,
        val deviceType: String?,
        val os: String?
    )

    private fun r(pattern: String, brand: String?, deviceType: String?, os: String?) =
        Rule(Regex(pattern, RegexOption.IGNORE_CASE), brand, deviceType, os)

    private const val PHONE_ANDROID = "Android Phone / Tablet"
    private const val TABLET_ANDROID = "Android Tablet"
    private const val NOT_ALNUM = "(?<![a-z0-9])"

    private val nameRules = listOf(
        r("${NOT_ALNUM}iphone", "Apple", "Phone (iPhone)", "iOS"),
        r("${NOT_ALNUM}ipad", "Apple", "Tablet (iPad)", "iPadOS"),
        r("${NOT_ALNUM}(macbook|imac|mac-?mini|mac-?pro|mac-?studio)", "Apple", "Mac Computer", "macOS"),
        r("${NOT_ALNUM}apple-?watch", "Apple", "Watch (Apple Watch)", "watchOS"),
        r("${NOT_ALNUM}(apple-?tv|homepod)", "Apple", "Media Device (Apple)", null),
        r("\\[tv\\]|samsung[-_ ]?(smart)?[-_ ]?tv|tizen", "Samsung", "Smart TV", "Embedded (Smart TV)"),
        r("lg[-_ ]?webos|webos|lgwebostv|lg[-_ ]?tv", "LG", "Smart TV", "Embedded (Smart TV)"),
        r("bravia", "Sony", "Smart TV", "Embedded (Smart TV)"),
        r("chromecast|google[-_ ]?(home|nest|tv)|nest[-_ ](hub|mini|audio|cam)", "Google", "Media / Smart Home", null),
        r("fire[-_ ]?tv|kindle|echo[-_ ](dot|show|plus|studio)|amazon", "Amazon", "Media / Smart Home", null),
        r("${NOT_ALNUM}galaxy[-_ ]?watch", "Samsung", "Watch (Galaxy Watch)", null),
        r("${NOT_ALNUM}galaxy[-_ ]?(tab|book)", "Samsung", TABLET_ANDROID, "Android"),
        r("${NOT_ALNUM}sm-[a-z]\\d{3}|${NOT_ALNUM}galaxy|samsung", "Samsung", PHONE_ANDROID, "Android"),
        r("redmi|xiaomi|miui|${NOT_ALNUM}poco|${NOT_ALNUM}mi[-_]?\\d{1,2}(?![0-9])", "Xiaomi", PHONE_ANDROID, "Android"),
        r("oppo|${NOT_ALNUM}cph\\d{4}|${NOT_ALNUM}reno[-_ ]?\\d", "OPPO", PHONE_ANDROID, "Android"),
        r("realme|${NOT_ALNUM}rmx\\d{4}", "realme", PHONE_ANDROID, "Android"),
        r("${NOT_ALNUM}(vivo(?!book)|iqoo)", "vivo", PHONE_ANDROID, "Android"),
        r("one[-_ ]?plus", "OnePlus", PHONE_ANDROID, "Android"),
        r("honor", "Honor", PHONE_ANDROID, "Android"),
        r("huawei|matepad|mediapad", "Huawei", PHONE_ANDROID, "Android"),
        r("${NOT_ALNUM}pixel[-_ ]?\\d", "Google", PHONE_ANDROID, "Android"),
        r("vivobook|zenbook|rog[-_ ]?strix|tuf[-_ ]?gaming", "ASUS", "Laptop / PC", "Windows"),
        r("lenovo|thinkpad|ideapad|thinkcentre", "Lenovo", "Laptop / PC", "Windows"),
        r("latitude|inspiron|optiplex|${NOT_ALNUM}dell", "Dell", "Laptop / PC", "Windows"),
        r("^(desktop|laptop|win|pc|ws|workstation)[-_][a-z0-9]{3,}", "Microsoft Windows", "Windows PC / Server", "Windows"),
        r("${NOT_ALNUM}(hp|npi)[0-9a-f]{6}(?![0-9a-f])|laserjet|officejet|deskjet", "HP", "Network Printer", null),
        r("epson[0-9a-f]{0,6}", "Epson", "Network Printer", null),
        r("${NOT_ALNUM}(brn|brw)[0-9a-f]{12}|brother", "Brother", "Network Printer", null),
        r("canon|pixma", "Canon", "Network Printer", null),
        r("${NOT_ALNUM}esp[-_ ]?(32|8266)|espressif", "Espressif", "IoT Device", "Embedded (IoT)"),
        r("tuya|smartlife", "Tuya", "IoT Device", "Embedded (IoT)"),
        r("^android[-_][0-9a-f]{8,}", null, PHONE_ANDROID, "Android")
    )

    private val bannerRules = listOf(
        r("hikvision|dnvrs-webs|app-webs", "Hikvision", "Camera / NVR", "Embedded (Camera)"),
        r("dahua|dh-(ipc|nvr|xvr)", "Dahua", "Camera / NVR", "Embedded (Camera)"),
        r("mikrotik|routeros", "MikroTik", "Router / Gateway", "Embedded (RouterOS / Linux)"),
        r("synology|diskstation", "Synology", "NAS Storage", "Embedded (NAS / Linux)"),
        r("qnap", "QNAP", "NAS Storage", "Embedded (NAS / Linux)"),
        r("tp-?link|tl-(wr|mr)|archer", "TP-Link", "Router / Gateway (Wi-Fi)", "Embedded (Router / Linux)"),
        r("asuswrt|asustek|rt-(ac|ax)\\d", "ASUS", "Router / Gateway (Wi-Fi)", "Embedded (Router / Linux)"),
        r("d-?link|dir-\\d{3}", "D-Link", "Router / Gateway", "Embedded (Router / Linux)"),
        r("tenda", "Tenda", "Router / Gateway", "Embedded (Router / Linux)"),
        r("netgear", "Netgear", "Router / Gateway", "Embedded (Router / Linux)"),
        r("zyxel", "ZyXEL", "Router / Gateway", "Embedded (Router / Linux)"),
        r("zte|zxhn", "ZTE", "Router / Gateway (Optical Modem)", "Embedded (Router / Linux)"),
        r("ubiquiti|unifi|ubnt", "Ubiquiti", "Access Point / Router", "Embedded (Linux)"),
        r("airtunes|airplay|airport|apple", "Apple", null, null),
        r("microsoft-windows|windows[-_ ]?\\d", "Microsoft Windows", "Windows PC / Server", "Windows")
    )

    fun infer(
        manufacturer: String?,
        names: List<Pair<String, String>>,
        banners: List<Pair<String, String>>
    ): VendorGuess? {
        if (!manufacturer.isNullOrBlank()) {
            val b = DeviceClassifier.simplifyVendorName(manufacturer)
            if (b.isNotBlank() && !b.equals("Unknown", true) && !b.equals("N/A", true)) {
                return VendorGuess(brand = b, source = "UPnP")
            }
        }
        for ((src, text) in names) {
            match(nameRules, text, src)?.let { return it }
        }
        for ((src, text) in banners) {
            match(bannerRules, text, src)?.let { return it }
        }
        return null
    }

    private fun match(rules: List<Rule>, text: String, source: String): VendorGuess? {
        if (text.isBlank() || text.equals("Unknown", true) || text.equals("N/A", true)) return null
        for (rule in rules) {
            if (rule.pattern.containsMatchIn(text)) {
                return VendorGuess(rule.brand, rule.deviceType, rule.os, source)
            }
        }
        return null
    }
}
