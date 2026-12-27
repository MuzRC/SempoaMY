package com.muzrc.sempoamy.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.muzrc.sempoamy.R
import com.muzrc.sempoamy.security.ParentPinSecurity

object ParentPinDialog {

    fun showUnlock(
        context: Context,
        pinSecurity: ParentPinSecurity,
        onUnlocked: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_parent_pin, null)
        val dialog = AlertDialog.Builder(context)
            .setView(view)
            .create()

        val tvTitle = view.findViewById<TextView>(R.id.tvPinTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvPinSubtitle)
        val etPin1 = view.findViewById<EditText>(R.id.etPinPrimary)
        val etPin2 = view.findViewById<EditText>(R.id.etPinConfirm)
        val tvError = view.findViewById<TextView>(R.id.tvPinError)
        val btnCancel = view.findViewById<TextView>(R.id.btnPinCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnPinConfirm)

        tvTitle.setText(R.string.pin_unlock_title)
        tvSubtitle.setText(R.string.pin_unlock_subtitle)
        etPin2.visibility = View.GONE
        btnConfirm.setText(R.string.btn_unlock)

        val existingLock = pinSecurity.getRemainingLockoutSeconds()
        if (existingLock > 0) {
            tvError.text = context.getString(R.string.pin_error_locked, existingLock)
            tvError.visibility = View.VISIBLE
        }

        btnConfirm.setOnClickListener {
            val entered = etPin1.text.toString().trim()
            if (!pinSecurity.isValidPinFormat(entered)) {
                tvError.setText(R.string.pin_error_format)
                tvError.visibility = View.VISIBLE
                return@setOnClickListener
            }

            val result = pinSecurity.verifyPin(entered)
            when (result.status) {
                ParentPinSecurity.VerifyStatus.SUCCESS -> {
                    dialog.dismiss()
                    onUnlocked()
                }
                ParentPinSecurity.VerifyStatus.WRONG_PIN -> {
                    etPin1.text.clear()
                    tvError.text = context.getString(R.string.pin_error_wrong, result.remainingAttempts)
                    tvError.visibility = View.VISIBLE
                }
                ParentPinSecurity.VerifyStatus.LOCKED_OUT -> {
                    etPin1.text.clear()
                    tvError.text = context.getString(R.string.pin_error_locked, result.remainingLockSeconds)
                    tvError.visibility = View.VISIBLE
                }
            }
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    fun showSetPin(
        context: Context,
        pinSecurity: ParentPinSecurity,
        onPinSaved: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_parent_pin, null)
        val dialog = AlertDialog.Builder(context)
            .setView(view)
            .create()

        val tvTitle = view.findViewById<TextView>(R.id.tvPinTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvPinSubtitle)
        val etPin1 = view.findViewById<EditText>(R.id.etPinPrimary)
        val etPin2 = view.findViewById<EditText>(R.id.etPinConfirm)
        val tvError = view.findViewById<TextView>(R.id.tvPinError)
        val btnCancel = view.findViewById<TextView>(R.id.btnPinCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnPinConfirm)

        tvTitle.setText(
            if (pinSecurity.hasPin()) R.string.pin_change_title else R.string.pin_setup_title
        )
        tvSubtitle.setText(R.string.pin_setup_subtitle)
        etPin2.visibility = View.VISIBLE
        btnConfirm.setText(R.string.btn_save)
        tvError.setTextColor(ContextCompat.getColor(context, R.color.accent_red))

        btnConfirm.setOnClickListener {
            val pin1 = etPin1.text.toString().trim()
            val pin2 = etPin2.text.toString().trim()

            if (!pinSecurity.isValidPinFormat(pin1)) {
                tvError.setText(R.string.pin_error_format)
                tvError.visibility = View.VISIBLE
                return@setOnClickListener
            }

            if (pin1 != pin2) {
                tvError.setText(R.string.pin_error_mismatch)
                tvError.visibility = View.VISIBLE
                return@setOnClickListener
            }

            if (pinSecurity.setPin(pin1)) {
                dialog.dismiss()
                onPinSaved()
            }
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
