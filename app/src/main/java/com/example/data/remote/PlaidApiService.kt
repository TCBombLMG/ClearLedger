package com.example.data.remote

import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

enum class PlaidEnvironment(val label: String, val baseUrl: String) {
    SANDBOX("Sandbox", "https://sandbox.plaid.com/"),
    PRODUCTION("Production", "https://production.plaid.com/")
}

object PlaidCredentials {
    fun clientId(): String = BuildConfig.PLAID_CLIENT_ID.trim()
    fun secret(): String = BuildConfig.PLAID_SECRET.trim()

    fun isConfigured(): Boolean {
        val id = clientId()
        val sec = secret()
        return id.isNotBlank() &&
            sec.isNotBlank() &&
            id != "MY_PLAID_CLIENT_ID" &&
            sec != "MY_PLAID_SECRET"
    }
}

@JsonClass(generateAdapter = true)
data class PlaidInstitutionsGetRequest(
    @Json(name = "client_id") val clientId: String,
    val secret: String,
    val count: Int = 20,
    val offset: Int = 0,
    @Json(name = "country_codes") val countryCodes: List<String> = listOf("US"),
    val options: PlaidInstitutionOptions? = null
)

@JsonClass(generateAdapter = true)
data class PlaidInstitutionOptions(
    val products: List<String> = listOf("transactions"),
    @Json(name = "include_optional_metadata") val includeOptionalMetadata: Boolean = true
)

@JsonClass(generateAdapter = true)
data class PlaidInstitutionsSearchRequest(
    @Json(name = "client_id") val clientId: String,
    val secret: String,
    val query: String,
    val products: List<String> = listOf("transactions"),
    @Json(name = "country_codes") val countryCodes: List<String> = listOf("US")
)

@JsonClass(generateAdapter = true)
data class PlaidInstitutionsResponse(
    val institutions: List<PlaidInstitution> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlaidInstitution(
    @Json(name = "institution_id") val institutionId: String = "",
    val name: String = "",
    val url: String? = null
)

@JsonClass(generateAdapter = true)
data class PlaidSandboxPublicTokenRequest(
    @Json(name = "client_id") val clientId: String,
    val secret: String,
    @Json(name = "institution_id") val institutionId: String,
    @Json(name = "initial_products") val initialProducts: List<String> = listOf("transactions")
)

@JsonClass(generateAdapter = true)
data class PlaidSandboxPublicTokenResponse(
    @Json(name = "public_token") val publicToken: String = ""
)

@JsonClass(generateAdapter = true)
data class PlaidExchangeTokenRequest(
    @Json(name = "client_id") val clientId: String,
    val secret: String,
    @Json(name = "public_token") val publicToken: String
)

@JsonClass(generateAdapter = true)
data class PlaidExchangeTokenResponse(
    @Json(name = "access_token") val accessToken: String = "",
    @Json(name = "item_id") val itemId: String = ""
)

@JsonClass(generateAdapter = true)
data class PlaidAccountsGetRequest(
    @Json(name = "client_id") val clientId: String,
    val secret: String,
    @Json(name = "access_token") val accessToken: String
)

@JsonClass(generateAdapter = true)
data class PlaidAccountsGetResponse(
    val accounts: List<PlaidAccountDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlaidAccountDto(
    @Json(name = "account_id") val accountId: String = "",
    val name: String = "",
    @Json(name = "official_name") val officialName: String? = null,
    val mask: String? = null,
    val type: String = "",
    val subtype: String? = null
)

@JsonClass(generateAdapter = true)
data class PlaidTransactionsGetRequest(
    @Json(name = "client_id") val clientId: String,
    val secret: String,
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "start_date") val startDate: String,
    @Json(name = "end_date") val endDate: String,
    val options: PlaidTransactionOptions = PlaidTransactionOptions()
)

@JsonClass(generateAdapter = true)
data class PlaidTransactionOptions(
    val count: Int = 100,
    val offset: Int = 0
)

@JsonClass(generateAdapter = true)
data class PlaidTransactionsGetResponse(
    val accounts: List<PlaidAccountDto> = emptyList(),
    val transactions: List<PlaidTransactionDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlaidTransactionDto(
    @Json(name = "transaction_id") val transactionId: String = "",
    @Json(name = "account_id") val accountId: String = "",
    val amount: Double = 0.0,
    val date: String = "",
    val name: String = "",
    @Json(name = "merchant_name") val merchantName: String? = null,
    val pending: Boolean = false,
    val category: List<String>? = null
)

interface PlaidApiService {
    @POST("institutions/get")
    suspend fun getInstitutions(
        @Body request: PlaidInstitutionsGetRequest
    ): Response<PlaidInstitutionsResponse>

    @POST("institutions/search")
    suspend fun searchInstitutions(
        @Body request: PlaidInstitutionsSearchRequest
    ): Response<PlaidInstitutionsResponse>

    @POST("sandbox/public_token/create")
    suspend fun createSandboxPublicToken(
        @Body request: PlaidSandboxPublicTokenRequest
    ): Response<PlaidSandboxPublicTokenResponse>

    @POST("item/public_token/exchange")
    suspend fun exchangePublicToken(
        @Body request: PlaidExchangeTokenRequest
    ): Response<PlaidExchangeTokenResponse>

    @POST("accounts/get")
    suspend fun getAccounts(
        @Body request: PlaidAccountsGetRequest
    ): Response<PlaidAccountsGetResponse>

    @POST("transactions/get")
    suspend fun getTransactions(
        @Body request: PlaidTransactionsGetRequest
    ): Response<PlaidTransactionsGetResponse>

    companion object {
        fun create(environment: PlaidEnvironment = PlaidEnvironment.SANDBOX): PlaidApiService {
            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(environment.baseUrl)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(PlaidApiService::class.java)
        }
    }
}
