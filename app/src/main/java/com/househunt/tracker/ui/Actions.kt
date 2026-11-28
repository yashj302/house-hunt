package com.househunt.tracker.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.househunt.tracker.data.ContactAction
import com.househunt.tracker.data.ListingLogic
import java.io.File

fun openMap(context: Context, latitude: Double, longitude: Double, label: String): Boolean {
    val link = ListingLogic.mapLink(latitude, longitude)
    val geo = Uri.parse(
        "geo:$latitude,$longitude?q=$latitude,$longitude(${Uri.encode(label)})",
    )
    val geoIntent = Intent(Intent.ACTION_VIEW, geo)
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
    return try {
        if (geoIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(geoIntent)
        } else {
            context.startActivity(webIntent)
        }
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    }
}

fun copyMapLink(context: Context, latitude: Double, longitude: Double) {
    val link = ListingLogic.mapLink(latitude, longitude)
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("Map link", link))
    Toast.makeText(context, "Map link copied", Toast.LENGTH_SHORT).show()
}

fun openContact(context: Context, contact: String): Boolean {
    val action = ListingLogic.contactAction(contact) ?: return false
    val intent = when (action) {
        is ContactAction.Phone -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.number}"))
        is ContactAction.Email -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(action.address)}"))
    }
    return try {
        context.startActivity(intent)
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    }
}

fun photoFileOrNull(viewModel: HouseHuntViewModel, name: String?): File? = viewModel.photoFile(name)
