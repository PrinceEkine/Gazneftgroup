package com.gazneftgroup.mail.core.network

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface MailApi {

    @POST("api/fetch-emails")
    suspend fun fetchEmails(@Body request: FetchEmailsRequest): FetchEmailsResponse

    @POST("api/fetch-message-body")
    suspend fun fetchMessageBody(@Body request: FetchMessageBodyRequest): FetchMessageBodyResponse

    @POST("api/update-flags")
    suspend fun updateFlags(@Body request: UpdateFlagsRequest): SimpleSuccessResponse

    @POST("api/send-email")
    suspend fun sendEmail(@Body request: SendEmailRequest): SendEmailResponse

    @POST("api/list-folders")
    suspend fun listFolders(@Body request: ListFoldersRequest): ListFoldersResponse

    /** Authenticated: the server mints and stores the OAuth `state` for this user. */
    @GET("api/auth/google/url")
    suspend fun googleAuthUrl(@Query("platform") platform: String = "android"): AuthUrlResponse

    @GET("api/auth/microsoft/url")
    suspend fun microsoftAuthUrl(@Query("platform") platform: String = "android"): AuthUrlResponse

    /** Redeems the OAuth claim code from the deep link (same user only). */
    @POST("api/auth/complete")
    suspend fun completeOAuth(@Body request: CompleteOAuthRequest): AddAccountResponse

    /** Links a password/app-password mailbox. The server tests and encrypts it. */
    @POST("api/accounts")
    suspend fun addAccount(@Body request: AddAccountRequest): AddAccountResponse

    /** Unlinks a mailbox and destroys its stored credentials. */
    @DELETE("api/accounts/{accountId}")
    suspend fun deleteAccount(@Path("accountId") accountId: String): SimpleSuccessResponse

    @POST("api/test-connection")
    suspend fun testConnection(@Body request: TestConnectionRequest): SimpleSuccessResponse
}
