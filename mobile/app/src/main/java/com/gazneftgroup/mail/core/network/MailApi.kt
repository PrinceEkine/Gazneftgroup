package com.gazneftgroup.mail.core.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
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

    @GET("api/auth/google/url")
    suspend fun googleAuthUrl(
        @Query("platform") platform: String = "android",
        @Query("state") state: String? = null
    ): AuthUrlResponse

    @GET("api/auth/microsoft/url")
    suspend fun microsoftAuthUrl(
        @Query("platform") platform: String = "android",
        @Query("state") state: String? = null
    ): AuthUrlResponse

    @POST("api/test-connection")
    suspend fun testConnection(@Body request: TestConnectionRequest): SimpleSuccessResponse
}
