/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.remote.messaging.impl.modal.cardslist

import android.graphics.drawable.Drawable
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.signature.ObjectKey
import com.duckduckgo.remote.messaging.api.Content
import com.duckduckgo.remote.messaging.impl.mappers.drawable
import java.io.File

interface ImageLoadListener {
    fun onImageLoadSuccess(source: ImageLoadSource)
    fun onImageLoadFailed(source: ImageLoadSource)
}

internal fun createGlideListener(
    listener: ImageLoadListener?,
    source: ImageLoadSource,
): RequestListener<Drawable>? = listener?.let {
    object : RequestListener<Drawable> {
        override fun onLoadFailed(
            e: GlideException?,
            model: Any?,
            target: Target<Drawable>,
            isFirstResource: Boolean,
        ): Boolean {
            it.onImageLoadFailed(source)
            return false
        }

        override fun onResourceReady(
            resource: Drawable,
            model: Any,
            target: Target<Drawable>?,
            dataSource: DataSource,
            isFirstResource: Boolean,
        ): Boolean {
            it.onImageLoadSuccess(source)
            return false
        }
    }
}

internal fun loadRemoteImage(
    imageView: ImageView,
    imageUrl: String?,
    imageFilePath: String?,
    placeholder: Content.Placeholder,
    listener: RequestListener<Drawable>? = null,
) {
    if (!imageUrl.isNullOrEmpty()) {
        val localFile = imageFilePath?.let { File(it) }
        val imageSource: Any = localFile ?: imageUrl
        Glide.with(imageView)
            .load(imageSource)
            .centerCrop()
            .error(placeholder.drawable(true))
            .apply {
                if (localFile != null) {
                    signature(ObjectKey(localFile.lastModified()))
                }
                if (listener != null) addListener(listener)
            }
            .transition(withCrossFade())
            .into(imageView)
    } else {
        Glide.with(imageView).clear(imageView)
        imageView.setImageResource(placeholder.drawable(true))
    }
}
