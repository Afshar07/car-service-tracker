package com.afshar.carservicetracker

internal object AppUpdateChecks {
    private val versionPattern = Regex("^v?(0|[1-9]\\d{0,5})\\.(0|[1-9]\\d{0,5})\\.(0|[1-9]\\d{0,5})$")

    fun version(value: String): List<Int> =
        requireNotNull(versionPattern.matchEntire(value)) { "Unsupported release version." }
            .groupValues.drop(1).map { it.toInt() }

    fun isNewer(candidate: String, installed: String): Boolean {
        val a = version(candidate)
        val b = version(installed)
        return a.zip(b).firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: false
    }

    fun parseChecksum(text: String, expectedName: String): String {
        val fields = text.trim().split(Regex("\\s+"))
        require(fields.size == 2 && fields[0].matches(Regex("[a-fA-F0-9]{64}"))
            && fields[1].removePrefix("*") == expectedName) { "Invalid release checksum." }
        return fields[0]
    }
}
