package com.achraf.beastbot

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = getSharedPreferences(BotService.PREFS, MODE_PRIVATE)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 40)
        }
        fun add(v: View) = col.addView(v)
        fun label(t: String) = TextView(this).apply {
            text = t; textSize = 15f; setPadding(0, 30, 0, 6)
        }

        add(TextView(this).apply { text = "BeastBot"; textSize = 26f })

        add(label("Coordonnees des betes sur la carte (X,Y separes par un espace)"))
        val targets = EditText(this).apply {
            hint = "123,456 130,470"
            setText(p.getString("targets", ""))
        }
        add(targets)

        add(label("Attente de la marche (secondes)"))
        val march = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((p.getLong("march", 25000) / 1000).toString())
        }
        add(march)

        add(label("Delai entre les taps (ms)"))
        val delay = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(p.getLong("delay", 350).toString())
        }
        add(delay)

        fun save() {
            p.edit()
                .putString("targets", targets.text.toString().trim())
                .putLong("march", (march.text.toString().toLongOrNull() ?: 25L) * 1000)
                .putLong("delay", delay.text.toString().toLongOrNull() ?: 350L)
                .apply()
        }

        add(Button(this).apply {
            text = "1) Activer le service d'accessibilite"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        add(Button(this).apply {
            text = "2) Sauvegarder les reglages"
            setOnClickListener {
                save()
                Toast.makeText(this@MainActivity, "Sauvegarde", Toast.LENGTH_SHORT).show()
            }
        })
        add(Button(this).apply {
            text = "3) Calibrer les boutons"
            setOnClickListener {
                save()
                val s = BotService.instance
                if (s == null) {
                    Toast.makeText(this@MainActivity, "Active d'abord le service (etape 1)", Toast.LENGTH_LONG).show()
                } else {
                    s.startCalibration()
                    moveTaskToBack(true)
                }
            }
        })
        add(label("Ensuite ouvre le jeu : bouton bleu flottant = demarrer, rouge = arreter."))

        setContentView(ScrollView(this).apply { addView(col) })
    }
}
