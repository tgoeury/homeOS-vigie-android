package io.github.tgoeury.vigie.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Permission d'accès au réseau local, obligatoire sur Android 17 pour une application qui
 * cible l'API 37. Sans elle, une connexion vers le LAN échoue par expiration du délai,
 * sans erreur explicite : il faut donc la vérifier avant de conclure à une panne du serveur.
 */
object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    /** La permission n'existe qu'à partir de l'API 37 ; avant, l'accès au LAN est libre. */
    val required: Boolean get() = Build.VERSION.SDK_INT >= 37

    fun granted(context: Context): Boolean =
        !required || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
}
