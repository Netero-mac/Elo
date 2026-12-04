package com.netero.elo.data

import android.content.Context
import android.graphics.Bitmap
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.netero.elo.util.PhotoUtil
import com.netero.elo.util.Photos
import com.netero.elo.util.Prefs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Tudo que fala com o Firebase fica aqui.
 *
 * Estrutura no Firestore:
 *  users/{uid}                      -> name, email, circleIds[]
 *  users/{uid}/points/{id}          -> histórico de trajetos (lat, lng, t)
 *  invites/{codigo}                 -> circleId, circleName
 *  circles/{id}                     -> name, code, ownerId, memberIds[]
 *  circles/{id}/members/{uid}       -> última localização, bateria, status
 *  circles/{id}/places/{id}         -> lugares com raio (Casa, Faculdade...)
 *  circles/{id}/events/{id}         -> chegadas, saídas e SOS
 */
object Repo {
    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    val uid: String? get() = auth.currentUser?.uid

    private const val DAY = 24L * 60 * 60 * 1000
    private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private fun users() = db.collection("users")
    fun circleRef(id: String): DocumentReference = db.collection("circles").document(id)

    // ---------------- Conta ----------------

    suspend fun signUp(ctx: Context, name: String, email: String, password: String) {
        val user = auth.createUserWithEmailAndPassword(email, password).await().user
            ?: error("Não foi possível criar a conta.")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build()).await()
        users().document(user.uid)
            .set(mapOf("name" to name, "email" to email), SetOptions.merge()).await()
        Prefs.setMyName(ctx, name)
    }

    suspend fun signIn(ctx: Context, email: String, password: String) {
        val user = auth.signInWithEmailAndPassword(email, password).await().user
            ?: error("Não foi possível entrar.")
        val doc = users().document(user.uid).get().await()
        val name = doc.getString("name")
            ?: user.displayName?.takeIf { it.isNotBlank() }
            ?: email.substringBefore("@")
        if (!doc.exists()) {
            users().document(user.uid)
                .set(mapOf("name" to name, "email" to email), SetOptions.merge()).await()
        }
        Prefs.setMyName(ctx, name)
    }

    suspend fun resetPassword(email: String) {
        auth.sendPasswordResetEmail(email).await()
    }

    fun signOut(ctx: Context) {
        auth.signOut()
        Prefs.clear(ctx)
    }

    fun myName(ctx: Context): String =
        Prefs.myName(ctx)
            ?: auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
            ?: auth.currentUser?.email?.substringBefore("@")
            ?: "Alguém"

    fun friendlyError(e: Throwable): String = when {
        e is FirebaseNetworkException ->
            "Sem conexão com a internet. Confira o Wi-Fi ou os dados móveis e tente de novo."
        e.message?.contains("CONFIGURATION_NOT_FOUND") == true ->
            "O login por e-mail ainda não foi ativado no Firebase."
        else -> friendlyErrorByType(e)
    }

    private fun friendlyErrorByType(e: Throwable): String = when (e) {
        is FirebaseAuthWeakPasswordException -> "Senha fraca: use pelo menos 6 caracteres."
        is FirebaseAuthUserCollisionException -> "Já existe uma conta com esse e-mail."
        is FirebaseAuthInvalidUserException -> "Não encontramos uma conta com esse e-mail."
        is FirebaseAuthInvalidCredentialsException -> "E-mail ou senha incorretos."
        is FirebaseFirestoreException -> when (e.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Sem permissão no banco. Confira se as regras do Firestore foram publicadas."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Sem conexão com o banco de dados. Confira a internet e se o Firestore foi criado no Firebase."
            else -> e.message ?: "Erro no banco de dados."
        }
        else -> e.message ?: "Algo deu errado."
    }

    // ---------------- Perfil ----------------

    fun userRef(userId: String): DocumentReference = users().document(userId)

    /** Troca (ou remove, com null) a foto de perfil. A foto vai no perfil; os círculos só recebem a "versão". */
    suspend fun setPhoto(circleIds: List<String>, photo: Bitmap?) {
        val me = uid ?: return
        val version = if (photo == null) 0L else System.currentTimeMillis()
        val data: Map<String, Any> = if (photo == null) {
            mapOf("photo" to FieldValue.delete(), "photoV" to 0L)
        } else {
            mapOf("photo" to PhotoUtil.toBase64(photo), "photoV" to version)
        }
        users().document(me).set(data, SetOptions.merge()).await()
        if (photo != null) Photos.put(me, version, photo) else Photos.remove(me)
        if (circleIds.isNotEmpty()) {
            val batch = db.batch()
            for (cid in circleIds) {
                batch.set(
                    circleRef(cid).collection("members").document(me),
                    mapOf("photoV" to version),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
        }
    }

    suspend fun setName(ctx: Context, circleIds: List<String>, name: String) {
        val me = uid ?: return
        users().document(me).set(mapOf("name" to name), SetOptions.merge()).await()
        auth.currentUser
            ?.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build())
            ?.await()
        Prefs.setMyName(ctx, name)
        if (circleIds.isNotEmpty()) {
            val batch = db.batch()
            for (cid in circleIds) {
                batch.set(
                    circleRef(cid).collection("members").document(me),
                    mapOf("name" to name),
                    SetOptions.merge()
                )
            }
            batch.commit().await()
        }
    }

    // ---------------- Círculos ----------------

    fun circlesQuery(uid: String): Query =
        db.collection("circles").whereArrayContains("memberIds", uid)

    private fun newCode(): String = (1..6).map { CODE_CHARS.random() }.joinToString("")

    /*
     * Criar/entrar roda em NonCancellable: assim que o círculo aparece na lista, a tela de
     * "Monte seu primeiro círculo" sai de cena e cancelaria a operação no meio, deixando o
     * círculo sem código de convite. Agora tudo vai até o fim.
     */
    suspend fun createCircle(ctx: Context, name: String): String = withContext(NonCancellable) {
        val me = uid ?: error("Faça login primeiro.")
        var code = newCode()
        repeat(5) {
            if (db.collection("invites").document(code).get().await().exists()) code = newCode()
        }
        val ref = db.collection("circles").document()
        ref.set(
            mapOf(
                "name" to name,
                "code" to code,
                "ownerId" to me,
                "memberIds" to listOf(me),
                "createdAt" to System.currentTimeMillis()
            )
        ).await()
        db.collection("invites").document(code)
            .set(mapOf("circleId" to ref.id, "circleName" to name)).await()
        afterJoin(ctx, ref.id)
        ref.id
    }

    suspend fun joinCircle(ctx: Context, rawCode: String): String = withContext(NonCancellable) {
        val me = uid ?: error("Faça login primeiro.")
        val code = rawCode.trim().uppercase()
        if (code.length != 6) error("O código tem 6 letras/números.")
        val invite = db.collection("invites").document(code).get().await()
        if (!invite.exists()) error("Código não encontrado. Confira as letras e números.")
        val circleId = invite.getString("circleId") ?: error("Convite inválido.")
        val mine = users().document(me).get().await()
        val already = (mine.get("circleIds") as? List<*>)?.contains(circleId) == true
        if (!already) {
            try {
                circleRef(circleId).update("memberIds", FieldValue.arrayUnion(me)).await()
            } catch (e: FirebaseFirestoreException) {
                // Se já estava na lista, a regra recusa a "mudança vazia"; seguimos em frente.
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
            }
        }
        afterJoin(ctx, circleId)
        circleId
    }

    private suspend fun afterJoin(ctx: Context, circleId: String) {
        val me = uid ?: return
        users().document(me)
            .set(mapOf("circleIds" to FieldValue.arrayUnion(circleId)), SetOptions.merge()).await()
        circleRef(circleId).collection("members").document(me)
            .set(
                mapOf("name" to myName(ctx), "sharing" to Prefs.isSharing(ctx)),
                SetOptions.merge()
            ).await()
        Prefs.setSelectedCircle(ctx, circleId)
    }

    /**
     * Conserta círculos que ficaram pela metade (sem convite, fora do perfil ou sem o
     * documento do membro). Roda ao abrir o mapa; não faz nada se estiver tudo certo.
     */
    suspend fun repairCircles(ctx: Context, circles: List<Circle>) {
        val me = uid ?: return
        val mine = users().document(me).get().await()
        val listed = (mine.get("circleIds") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        for (c in circles) {
            try {
                if (c.id !in listed) {
                    users().document(me)
                        .set(mapOf("circleIds" to FieldValue.arrayUnion(c.id)), SetOptions.merge()).await()
                }
                val member = circleRef(c.id).collection("members").document(me).get().await()
                if (!member.exists()) {
                    circleRef(c.id).collection("members").document(me)
                        .set(
                            mapOf("name" to myName(ctx), "sharing" to Prefs.isSharing(ctx)),
                            SetOptions.merge()
                        ).await()
                }
                if (c.code.isNotEmpty()) {
                    val invite = db.collection("invites").document(c.code).get().await()
                    if (!invite.exists()) {
                        db.collection("invites").document(c.code)
                            .set(mapOf("circleId" to c.id, "circleName" to c.name)).await()
                    }
                }
            } catch (_: Exception) {
                // sem internet ou sem permissão: tenta de novo na próxima vez
            }
        }
    }

    suspend fun leaveCircle(circleId: String) {
        val me = uid ?: return
        circleRef(circleId).collection("members").document(me).delete().await()
        circleRef(circleId).update("memberIds", FieldValue.arrayRemove(me)).await()
        users().document(me)
            .set(mapOf("circleIds" to FieldValue.arrayRemove(circleId)), SetOptions.merge()).await()
    }

    // ---------------- Membros, lugares e eventos ----------------

    fun membersQuery(circleId: String): Query = circleRef(circleId).collection("members")

    fun placesQuery(circleId: String): Query =
        circleRef(circleId).collection("places").orderBy("name")

    fun eventsQuery(circleId: String, limit: Long = 60): Query =
        circleRef(circleId).collection("events")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)

    fun eventsSince(circleId: String, since: Long): Query =
        circleRef(circleId).collection("events").whereGreaterThan("createdAt", since)

    suspend fun addPlace(circleId: String, name: String, lat: Double, lng: Double, radius: Double) {
        circleRef(circleId).collection("places").add(
            mapOf(
                "name" to name,
                "lat" to lat,
                "lng" to lng,
                "radius" to radius,
                "createdBy" to (uid ?: ""),
                "createdAt" to System.currentTimeMillis()
            )
        ).await()
    }

    suspend fun updatePlace(circleId: String, placeId: String, name: String, lat: Double, lng: Double, radius: Double) {
        circleRef(circleId).collection("places").document(placeId).update(
            mapOf("name" to name, "lat" to lat, "lng" to lng, "radius" to radius)
        ).await()
    }

    suspend fun deletePlace(circleId: String, placeId: String) {
        circleRef(circleId).collection("places").document(placeId).delete().await()
    }

    private fun eventMap(
        ctx: Context, type: String, placeName: String, lat: Double, lng: Double
    ): Map<String, Any> = mapOf(
        "type" to type,
        "uid" to (uid ?: ""),
        "name" to myName(ctx),
        "placeName" to placeName,
        "lat" to lat,
        "lng" to lng,
        "createdAt" to System.currentTimeMillis()
    )

    /** Usado pelo serviço (não espera resposta; o Firestore envia quando tiver internet). */
    fun postEvent(ctx: Context, circleId: String, type: String, placeName: String, lat: Double, lng: Double) {
        if (uid == null) return
        circleRef(circleId).collection("events").add(eventMap(ctx, type, placeName, lat, lng))
    }

    suspend fun sendSos(ctx: Context, circleIds: List<String>, lat: Double, lng: Double) {
        if (uid == null || circleIds.isEmpty()) return
        val batch = db.batch()
        for (cid in circleIds) {
            batch.set(
                circleRef(cid).collection("events").document(),
                eventMap(ctx, CircleEvent.SOS, "", lat, lng)
            )
        }
        batch.commit().await()
    }

    // ---------------- Localização ----------------

    fun writeLocation(circleIds: List<String>, data: Map<String, Any>, placeByCircle: Map<String, String>) {
        val me = uid ?: return
        if (circleIds.isEmpty()) return
        val batch = db.batch()
        for (cid in circleIds) {
            batch.set(
                circleRef(cid).collection("members").document(me),
                data + ("placeName" to (placeByCircle[cid] ?: "")),
                SetOptions.merge()
            )
        }
        batch.commit()
    }

    fun setSharingFlag(circleIds: List<String>, sharing: Boolean) {
        val me = uid ?: return
        if (circleIds.isEmpty()) return
        val batch = db.batch()
        for (cid in circleIds) {
            batch.set(
                circleRef(cid).collection("members").document(me),
                mapOf("sharing" to sharing),
                SetOptions.merge()
            )
        }
        batch.commit()
    }

    /** Grava um lote de pontos do trajeto num documento só (economiza gravações). */
    fun addHistoryChunk(points: List<HistoryPoint>) {
        val me = uid ?: return
        if (points.isEmpty()) return
        users().document(me).collection("points").add(
            mapOf(
                "t" to points.first().t,
                "tEnd" to points.last().t,
                "pts" to points.map { mapOf("la" to it.lat, "lo" to it.lng, "t" to it.t, "a" to it.acc) }
            )
        )
    }

    suspend fun history(memberUid: String, from: Long, to: Long): List<HistoryPoint> =
        users().document(memberUid).collection("points")
            // um lote pode começar um pouco antes da meia-noite
            .whereGreaterThanOrEqualTo("t", from - 15 * 60_000L)
            .whereLessThan("t", to)
            .orderBy("t")
            .get().await()
            .documents
            .flatMap { it.toHistoryPoints() }
            .filter { it.t in from until to }
            .sortedBy { it.t }

    /** Apaga pontos com mais de 7 dias (o histórico guarda só a última semana). */
    fun cleanupOldHistory() {
        val me = uid ?: return
        users().document(me).collection("points")
            .whereLessThan("t", System.currentTimeMillis() - 7 * DAY)
            .limit(400)
            .get()
            .addOnSuccessListener { snap ->
                if (snap.isEmpty) return@addOnSuccessListener
                val batch = db.batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.commit()
            }
    }
}
