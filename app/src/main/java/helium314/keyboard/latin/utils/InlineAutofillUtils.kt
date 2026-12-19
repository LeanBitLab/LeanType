/*
 * Copyright (C) 2019 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0
 */

package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.AttributeSet
import android.util.Size
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionsRequest
import helium314.keyboard.latin.suggestions.SuggestionChip
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.inline.InlineContentView
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.AttrRes
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

@SuppressLint("RestrictedApi")
@RequiresApi(api = Build.VERSION_CODES.R)
object InlineAutofillUtils {

    /** [chipHeight] is the height of the pill the suggestions sit in (null if the strip does not exist yet). */
    fun createInlineSuggestionRequest(context: Context, chipHeight: Int?): InlineSuggestionsRequest {
        val colors = Settings.getValues().mColors
        val chipBgDrawableId = androidx.autofill.R.drawable.autofill_inline_suggestion_chip_background
        // the chips sit inside the suggestion pill of the strip, which has the background: no second pill
        val chipBgColor = android.graphics.Color.TRANSPARENT
        val margin = SuggestionChip.contentMargin(context.resources)
        val chipTextColor = colors.get(ColorType.KEY_TEXT)
        val chipTextHintColor = colors.get(ColorType.KEY_HINT_TEXT)

        val stylesBuilder = UiVersions.newStylesBuilder()
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(
                ViewStyle.Builder()
                    .setBackground(Icon.createWithResource(context, chipBgDrawableId).setTint(chipBgColor))
                    .setPadding(0, 0, 0, 0)
                    .build()
            )
            .setChipStyle(
                ViewStyle.Builder()
                    .setBackground(Icon.createWithResource(context, chipBgDrawableId).setTint(chipBgColor))
                    .setPadding(margin, 0, margin, 0) // the library default is much wider than the margin above and below the icon
                    .build()
            )
            .setStartIconStyle(
                ImageViewStyle.Builder().setLayoutMargin(0, 0, 0, 0).apply {
                    // same margin on all sides: the icon is as high as the pill minus the margin above and below
                    if (chipHeight != null) setMaxHeight((chipHeight - 2 * margin).coerceAtLeast(1)).setMaxWidth((chipHeight - 2 * margin).coerceAtLeast(1))
                }.build()
            )
            .setTitleStyle(
                TextViewStyle.Builder()
                    .setTextColor(chipTextColor)
                    .setTextSize(12f)
                    .build()
            )
            .setSubtitleStyle(
                TextViewStyle.Builder()
                    .setTextColor(chipTextHintColor)
                    .setTextSize(10f)
                    .build()
            )
            .setEndIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, 0, 0).build())
            .build()
        stylesBuilder.addStyle(style)
        val stylesBundle = stylesBuilder.build()

        val height = context.resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
        val min = Size(100, height)
        val max = Size(740, height)

        // Three InlinePresentationSpec are required for some password managers
        val presentationSpecs = ArrayList<InlinePresentationSpec>()
        presentationSpecs.add(InlinePresentationSpec.Builder(min, max).setStyle(stylesBundle).build())
        presentationSpecs.add(InlinePresentationSpec.Builder(min, max).setStyle(stylesBundle).build())
        presentationSpecs.add(InlinePresentationSpec.Builder(min, max).setStyle(stylesBundle).build())

        return InlineSuggestionsRequest.Builder(presentationSpecs)
            .setMaxSuggestionCount(6)
            .build()
    }

    fun createView(
        inlineSuggestions: List<InlineSuggestion>,
        context: Context
    ): InlineContentClipView {
        val container = LinearLayout(context)
        for (inlineSuggestion in inlineSuggestions) {
            inlineSuggestion.inflate(
                context,
                Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                context.mainExecutor
            ) { view ->
                if (view != null) {
                    container.addView(view)
                }
            }
        }

        val inlineSuggestionView = HorizontalScrollView(context)
        inlineSuggestionView.isHorizontalScrollBarEnabled = false
        inlineSuggestionView.overScrollMode = View.OVER_SCROLL_NEVER
        inlineSuggestionView.addView(container)

        val scrollableSuggestionsClip = InlineContentClipView(context)
        scrollableSuggestionsClip.addView(inlineSuggestionView)
        return scrollableSuggestionsClip
    }

    /**
     * This class is a container for showing {@link InlineContentView}s for cases
     * where you want to ensure they appear only in a given area in your app. An
     * example is having a scrollable list of items. Note that without this container
     * the InlineContentViews' surfaces would cover parts of your app as these surfaces
     * are owned by another process and always appearing on top of your app.
     */
    class InlineContentClipView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        @AttrRes defStyleAttr: Int = 0
    ) : FrameLayout(context, attrs, defStyleAttr) {
        private val mOnDrawListener = ViewTreeObserver.OnDrawListener {
            clipDescendantInlineContentViews()
        }
        private val mParentBounds = Rect()
        private val mContentBounds = Rect()

        init {
            val backgroundView = SurfaceView(context)
            backgroundView.setZOrderOnTop(true)
            backgroundView.holder.setFormat(PixelFormat.TRANSPARENT)
            addView(backgroundView)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnDrawListener(mOnDrawListener)
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            viewTreeObserver.removeOnDrawListener(mOnDrawListener)
        }

        private fun clipDescendantInlineContentViews() {
            mParentBounds.right = width
            mParentBounds.bottom = height
            clipDescendantInlineContentViews(this)
        }

        private fun clipDescendantInlineContentViews(root: View?) {
            if (root == null) return
            if (root is InlineContentView) {
                mContentBounds.set(mParentBounds)
                offsetRectIntoDescendantCoords(root, mContentBounds)
                root.clipBounds = mContentBounds
                return
            }
            if (root is ViewGroup) {
                val childCount = root.childCount
                for (i in 0 until childCount) {
                    val child = root.getChildAt(i)
                    clipDescendantInlineContentViews(child)
                }
            }
        }
    }
}
