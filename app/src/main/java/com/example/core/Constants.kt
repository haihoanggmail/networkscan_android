package com.example.core

object Constants {
    val QUICK_PORTS = intArrayOf(
        21, 22, 23, 53, 80, 135, 139, 443, 445, 515, 548, 554, 631,
        1433, 3306, 3389, 5000, 5001, 5900, 8000, 8080, 8443, 8899, 9100, 37777
    )

    val FULL_PORTS = intArrayOf(
        21, 22, 23, 25, 53, 67, 68, 80, 81, 88, 110, 111, 123, 135, 137, 139,
        143, 161, 389, 443, 445, 465, 502, 514, 515, 548, 554, 587, 631, 636,
        873, 993, 995, 1025, 1194, 1433, 1521, 1723, 1883, 1900, 2049, 2082,
        2083, 2181, 2375, 2376, 3000, 3128, 3306, 3389, 3690, 4000, 4443,
        4500, 4848, 5000, 5001, 5060, 5353, 5432, 5672, 5900, 5901, 5984,
        6000, 6379, 6443, 7000, 7001, 7070, 7474, 7547, 8000, 8008, 8009,
        8080, 8081, 8086, 8088, 8090, 8112, 8181, 8291, 8443, 8554, 8880,
        8883, 8888, 8899, 9000, 9001, 9042, 9090, 9100, 9200, 9443, 9988,
        9999, 10000, 11211, 15672, 27017, 32400, 34567, 37777, 49152
    )

    val CAMERA_PORTS = intArrayOf(554, 8000, 37777, 8899, 80, 8080, 8554, 34567)

    val TOP_100_PORTS = intArrayOf(
        20, 21, 22, 23, 25, 53, 67, 68, 69, 80, 81, 88, 110, 111, 119, 123, 135, 137, 138, 139,
        143, 161, 162, 179, 389, 443, 445, 465, 500, 502, 514, 515, 548, 554, 587, 631, 636, 873,
        902, 993, 995, 1025, 1080, 1194, 1433, 1434, 1521, 1701, 1723, 1812, 1883, 1900, 2000,
        2049, 2082, 2083, 2086, 2087, 2095, 2096, 2181, 2222, 2375, 2376, 3000, 3128, 3306, 3389,
        3690, 4443, 4500, 4848, 5000, 5001, 5060, 5222, 5432, 5555, 5601, 5672, 5900, 5901, 5985,
        6379, 6443, 7001, 7070, 7547, 8000, 8008, 8080, 8081, 8088, 8291, 8443, 8880, 8888, 9000,
        9090, 9100, 9200, 9443, 10000, 11211, 27017, 32400, 37777
    )

    val WEB_ADMIN_PORTS = intArrayOf(
        80, 81, 82, 88, 443, 554, 2082, 2083, 2086, 2087, 2222, 3000, 4443,
        5000, 5001, 7001, 7547, 8000, 8008, 8080, 8081, 8088, 8181, 8291, 8443, 8880, 8888, 9000, 9090, 9443, 10000
    )

    val PORT_NAMES: Map<Int, String> = mapOf(
        20 to "FTP-Data", 21 to "FTP", 22 to "SSH", 23 to "Telnet", 25 to "SMTP",
        53 to "DNS", 67 to "DHCP", 68 to "DHCP", 69 to "TFTP", 80 to "HTTP",
        81 to "HTTP-Alt", 82 to "HTTP-Mgmt", 88 to "Kerberos", 110 to "POP3",
        111 to "RPCBind", 123 to "NTP", 135 to "MS-RPC", 137 to "NetBIOS-NS",
        138 to "NetBIOS-DGM", 139 to "NetBIOS-SSN", 143 to "IMAP", 161 to "SNMP",
        162 to "SNMP-Trap", 179 to "BGP", 389 to "LDAP", 443 to "HTTPS",
        445 to "SMB", 465 to "SMTPS", 500 to "ISAKMP/VPN", 502 to "Modbus",
        514 to "Syslog", 515 to "LPD/Printer", 548 to "AFP", 554 to "RTSP",
        587 to "SMTP-Sub", 631 to "IPP/CUPS", 636 to "LDAPS", 873 to "Rsync",
        902 to "VMware", 993 to "IMAPS", 995 to "POP3S", 1080 to "SOCKS",
        1194 to "OpenVPN", 1433 to "MSSQL", 1434 to "MSSQL-UDP", 1521 to "Oracle",
        1701 to "L2TP", 1723 to "PPTP", 1812 to "RADIUS", 1883 to "MQTT",
        1900 to "UPnP/SSDP", 2000 to "MikroTik-BW", 2049 to "NFS", 2082 to "cPanel",
        2083 to "cPanel-SSL", 2086 to "WHM", 2087 to "WHM-SSL", 2181 to "ZooKeeper",
        2222 to "DirectAdmin/SSH", 2375 to "Docker", 2376 to "Docker-TLS",
        3000 to "Dev/Grafana", 3128 to "Proxy", 3306 to "MySQL", 3389 to "RDP",
        3690 to "SVN", 4443 to "HTTPS-Alt", 4500 to "IPsec-NAT", 4848 to "GlassFish",
        5000 to "Synology/UPnP", 5001 to "Synology-SSL", 5060 to "SIP", 5222 to "XMPP",
        5353 to "mDNS", 5432 to "PostgreSQL", 5555 to "ADB", 5601 to "Kibana",
        5672 to "RabbitMQ", 5900 to "VNC", 5901 to "VNC-1", 5985 to "WinRM",
        6379 to "Redis", 6443 to "K8s-API", 7001 to "WebLogic", 7070 to "RTSP-Alt",
        7547 to "TR-069", 8000 to "Hikvision/Web", 8008 to "Chromecast",
        8009 to "AJP/Cast", 8080 to "HTTP-Proxy", 8081 to "HTTP-Admin",
        8088 to "HTTP-Alt", 8181 to "Mgmt-Web", 8291 to "MikroTik-Winbox",
        8443 to "HTTPS-Alt", 8554 to "RTSP-Alt", 8880 to "HTTP-Alt",
        8883 to "MQTT-TLS", 8888 to "HTTP-Alt", 8899 to "ONVIF", 9000 to "Web-App",
        9090 to "Cockpit/Mgmt", 9100 to "RAW-Print", 9200 to "Elasticsearch",
        9443 to "HTTPS-Mgmt", 9988 to "SADP", 10000 to "Webmin",
        11211 to "Memcached", 27017 to "MongoDB", 32400 to "Plex",
        34567 to "XMEye-DVR", 37777 to "Dahua-DVR"
    )

    val MAC_PREFIX_DB: Map<String, Pair<String, String>> = mapOf(
        "00:0C:29" to ("VMware" to "VMware Virtual Machine"),
        "00:50:56" to ("VMware" to "VMware Virtual Machine"),
        "08:00:27" to ("Oracle VirtualBox" to "VirtualBox Virtual Machine"),
        "00:15:5D" to ("Microsoft Hyper-V" to "Hyper-V Virtual Machine"),
        "B8:27:EB" to ("Raspberry Pi" to "Embedded PC (Raspberry Pi)"),
        "DC:A6:32" to ("Raspberry Pi" to "Embedded PC (Raspberry Pi)"),
        "E4:5F:01" to ("Raspberry Pi" to "Embedded PC (Raspberry Pi)"),
        "2C:CF:67" to ("Raspberry Pi" to "Embedded PC (Raspberry Pi)"),
        "18:FE:34" to ("Espressif" to "IoT Device"),
        "24:0A:C4" to ("Espressif" to "IoT Device"),
        "30:AE:A4" to ("Espressif" to "IoT Device"),
        "CC:50:E3" to ("Espressif" to "IoT Device"),
        "C0:56:27" to ("Hikvision" to "Camera / NVR"),
        "4C:BD:8F" to ("Hikvision" to "Camera / NVR"),
        "54:C4:15" to ("Hikvision" to "Camera / NVR"),
        "BC:AD:28" to ("Hikvision" to "Camera / NVR"),
        "E0:50:8B" to ("Dahua" to "Camera / NVR"),
        "3C:EF:8C" to ("Dahua" to "Camera / NVR"),
        "4C:11:BF" to ("Dahua" to "Camera / NVR"),
        "90:02:A9" to ("Dahua" to "Camera / NVR"),
        "00:11:32" to ("Synology" to "NAS Storage"),
        "00:08:9B" to ("QNAP" to "NAS Storage"),
        "24:5E:BE" to ("QNAP" to "NAS Storage"),
        "D4:CA:6D" to ("MikroTik" to "Router / Gateway"),
        "4C:5E:0C" to ("MikroTik" to "Router / Gateway"),
        "64:D1:54" to ("MikroTik" to "Router / Gateway"),
        "B8:69:F4" to ("MikroTik" to "Router / Gateway"),
        "18:E8:29" to ("Ubiquiti" to "Access Point / Router"),
        "78:8A:20" to ("Ubiquiti" to "Access Point / Router"),
        "F0:9F:C2" to ("Ubiquiti" to "Access Point / Router"),
        "FC:EC:DA" to ("Ubiquiti" to "Access Point / Router"),
        "50:C7:BF" to ("TP-Link" to "Router / Gateway (Wi-Fi)"),
        "E8:DE:27" to ("TP-Link" to "Router / Gateway (Wi-Fi)"),
        "98:DA:C4" to ("TP-Link" to "Router / Gateway (Wi-Fi)"),
        "C0:06:C3" to ("TP-Link" to "Router / Gateway (Wi-Fi)"),
        "C8:3A:35" to ("Tenda" to "Router / Gateway"),
        "D8:32:14" to ("Tenda" to "Router / Gateway"),
        "04:92:26" to ("ASUS" to "Router / Gateway (Wi-Fi)"),
        "2C:FD:A1" to ("ASUS" to "Laptop / PC")
    )

    val HOST_RULES: List<Pair<Regex, String>> = listOf(
        Regex("iphone", RegexOption.IGNORE_CASE) to "Phone (iPhone)",
        Regex("ipad", RegexOption.IGNORE_CASE) to "Tablet (iPad)",
        Regex("macbook|imac|macmini|mac-mini|macpro", RegexOption.IGNORE_CASE) to "Mac Computer",
        Regex("android|galaxy|redmi|xiaomi|oppo|vivo|realme|pixel|huawei|oneplus", RegexOption.IGNORE_CASE) to "Android Phone / Tablet",
        Regex("desktop-|laptop-|win-|pc-", RegexOption.IGNORE_CASE) to "Windows PC / Laptop",
        Regex("hikvision|ipc|nvr|dvr|cam", RegexOption.IGNORE_CASE) to "Camera / NVR",
        Regex("synology|diskstation|qnap|nas", RegexOption.IGNORE_CASE) to "NAS Storage",
        Regex("printer|epson|brother|canon|laserjet", RegexOption.IGNORE_CASE) to "Network Printer",
        Regex("esp32|esp8266|tuya|shelly|sonoff", RegexOption.IGNORE_CASE) to "IoT Device",
        Regex("tv|bravia|webos|tizen|chromecast", RegexOption.IGNORE_CASE) to "Smart TV / Media",
        Regex("router|gateway|mikrotik|archer|tplink|unifi|openwrt", RegexOption.IGNORE_CASE) to "Router / Gateway"
    )
}
