package com.example.util

import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.model.MediaFolder
import com.example.data.model.MediaType

/**
 * Provides the unified glossy light sky-blue 3D folder icon asset for all folders in JitPlay.
 */
object FolderIconResolver {

    @DrawableRes
    val DEFAULT_SKY_BLUE_ICON_RES: Int = R.drawable.img_folder_sky_blue_3d

    @DrawableRes
    fun resolveFolderIconRes(folder: MediaFolder): Int = DEFAULT_SKY_BLUE_ICON_RES

    @DrawableRes
    fun resolveFolderIconRes(
        folderName: String,
        folderPath: String = "",
        primaryMediaType: MediaType? = null
    ): Int = DEFAULT_SKY_BLUE_ICON_RES
}
