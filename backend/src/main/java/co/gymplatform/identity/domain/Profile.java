package co.gymplatform.identity.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** Perfil visible para otros miembros (tabla "profiles", migracion V2). */
@Entity
@Table(name = "profiles")
public class Profile {

	@Id
	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "alias", nullable = false, length = 30)
	private String alias;

	@Column(name = "photo_key", length = 300)
	private String photoKey;

	@Column(name = "bio", length = 300)
	private String bio;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Profile() {
	}

	public Profile(UUID userId, String alias) {
		this.userId = userId;
		this.alias = alias;
	}

	/** Biografia ya limpia (texto plano) o null para borrarla. */
	public void changeBio(String cleanBio) {
		this.bio = cleanBio;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getAlias() {
		return alias;
	}

	public String getPhotoKey() {
		return photoKey;
	}

	public String getBio() {
		return bio;
	}

}
