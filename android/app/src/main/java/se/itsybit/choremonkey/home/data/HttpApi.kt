package se.itsybit.choremonkey.home.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import se.itsybit.choremonkey.home.core.ApiActivity
import se.itsybit.choremonkey.home.core.ApiException
import se.itsybit.choremonkey.home.core.ApiListedChore
import se.itsybit.choremonkey.home.core.ApiMember
import se.itsybit.choremonkey.home.core.ApiPayPeriod
import se.itsybit.choremonkey.home.core.ChoreService
import se.itsybit.choremonkey.home.core.FamilyService
import se.itsybit.choremonkey.home.core.MyChores
import se.itsybit.choremonkey.home.core.PayService
import se.itsybit.choremonkey.home.core.ReminderService
import se.itsybit.choremonkey.home.core.Session

/** The ChoreMonkey API, the same endpoints the web app uses. */
class HttpApi(private val baseUrl: String) : ChoreService, FamilyService, PayService, ReminderService {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable private data class Members(val members: List<ApiMember>)
    @Serializable private data class Chores(val chores: List<ApiListedChore>)
    @Serializable private data class Activities(val activities: List<ApiActivity>)

    override suspend fun myChores(session: Session): MyChores =
        json.decodeFromString(request("households/${session.householdId}/my-chores?memberId=${session.memberId}"))

    override suspend fun memberName(session: Session): String? =
        members(session.householdId).firstOrNull { it.memberId == session.memberId }?.nickname

    override suspend fun chores(householdId: String): List<ApiListedChore> =
        json.decodeFromString<Chores>(request("households/$householdId/chores")).chores

    override suspend fun members(householdId: String): List<ApiMember> =
        json.decodeFromString<Members>(request("households/$householdId/members")).members

    override suspend fun activity(householdId: String): List<ApiActivity> =
        json.decodeFromString<Activities>(request("households/$householdId/activity")).activities

    override suspend fun currentPay(householdId: String, memberId: String?): ApiPayPeriod {
        val of = if (memberId == null) "" else "?memberId=$memberId"
        return json.decodeFromString(request("households/$householdId/salary/current$of"))
    }

    override suspend fun complete(session: Session, choreId: String) {
        // Ids come from the API, but one that is not an id must not end up in a path.
        require(choreId.all { it.isLetterOrDigit() || it == '-' })
        request(
            "households/${session.householdId}/chores/$choreId/complete",
            body = """{"memberId":"${session.memberId}"}""",
        )
    }

    /** Whether a household has this short name. The caller has already checked its characters. */
    suspend fun familyExists(slug: String): Boolean = try {
        request("h/$slug")
        true
    } catch (e: ApiException) {
        if (e.status == 404) false else throw e
    }

    private suspend fun request(path: String, body: String? = null): String = withContext(Dispatchers.IO) {
        val connection = URL("$baseUrl/api/$path").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            // The host can take a while to wake. A send waits longer: giving up early is what makes it unclear.
            connection.readTimeout = if (body == null) 30_000 else 60_000
            connection.useCaches = false
            if (body != null) {
                val bytes = body.toByteArray()
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                // A streamed body cannot be replayed, so Android never silently sends it a second time.
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw ApiException(status)
            connection.inputStream.use { it.readBytes().decodeToString() }
        } catch (e: SecurityException) {
            throw IOException(e)
        } finally {
            connection.disconnect()
        }
    }
}
