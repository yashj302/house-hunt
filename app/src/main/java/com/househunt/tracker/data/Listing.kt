package com.househunt.tracker.data

data class Listing(
    val id: String,
    val buildingName: String,
    val description: String,
    val monthlyRent: Double,
    val currency: String,
    val contact: String,
    val photo1: String?,
    val photo2: String?,
    val latitude: Double?,
    val longitude: Double?,
    val shortlisted: Boolean,
    val contacted: Boolean,
    val visited: Boolean,
    val notes: String,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun hasLocation(): Boolean = latitude != null && longitude != null

    fun badges(): List<String> = buildList {
        if (shortlisted) add("Shortlisted")
        if (contacted) add("Contacted")
        if (visited) add("Visited")
        if (isEmpty()) add("New")
    }
}
