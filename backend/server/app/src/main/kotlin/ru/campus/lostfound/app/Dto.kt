package ru.campus.lostfound.app

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import ru.campus.lostfound.lostfound.*

@Serializable data class RegisterRequest(
    val name: String,
    val email: String,
    val password: String,
)

@Serializable data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable data class ClaimRequest(
    val evidence: String,
    val contact: String,
    val meetingCampus: String? = null,
)

@Serializable data class PostRequest(
    val type: String,
    val title: String,
    val description: String,
    val category: String,
    val campus: String,
    val location: String,
    val eventDate: String,
) {
    fun domain() =
        PostDetails(
            enumValue<PostType>(type, "type"),
            title,
            description,
            enumValue<Category>(category, "category"),
            campus,
            location,
            dateValue(eventDate, "eventDate"),
        )
}

@Serializable data class UserResponse(
    val id: String,
    val name: String,
    val email: String,
)

@Serializable data class ProfileResponse(
    val id: String,
    val name: String,
    val email: String,
    val rating: Long,
)

@Serializable data class ReturnPartner(
    val name: String,
    val rating: Long,
)

@Serializable data class LoginResponse(
    val user: UserResponse,
    val token: String,
    val expiresAt: String,
)

@Serializable data class PostResponse(
    val id: String,
    val authorId: String,
    val type: String,
    val title: String,
    val description: String,
    val category: String,
    val campus: String,
    val location: String,
    val eventDate: String,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val partner: ReturnPartner? = null,
)

@Serializable data class ClaimResponse(
    val id: String,
    val postId: String,
    val applicantId: String,
    val evidence: String,
    val contact: String,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val meetingCampus: String?,
)

@Serializable data class PostPage(
    val items: List<PostResponse>,
    val limit: Int,
    val offset: Int,
)

@Serializable data class ClaimPage(
    val items: List<ClaimResponse>,
    val limit: Int,
    val offset: Int,
)

@Serializable data class ApiError(
    val code: String,
    val message: String,
    val requestId: String,
)

@Serializable data class HealthResponse(
    val status: String,
)

fun Post.response() =
    PostResponse(
        id.toString(),
        authorId.toString(),
        details.type.name,
        details.title,
        details.description,
        details.category.name,
        campusLabel(details.campus),
        details.location,
        details.eventDate.toString(),
        status.name,
        createdAt.toString(),
        updatedAt.toString(),
    )

fun Claim.response() =
    ClaimResponse(
        id.toString(),
        postId.toString(),
        applicantId.toString(),
        evidence,
        contact,
        status.name,
        createdAt.toString(),
        updatedAt.toString(),
        meetingCampus,
    )
