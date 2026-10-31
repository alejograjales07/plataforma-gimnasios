package co.gymplatform.identity.infrastructure;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.identity.domain.DocumentType;
import co.gymplatform.identity.domain.UserPrivateData;

public interface UserPrivateDataRepository extends JpaRepository<UserPrivateData, UUID> {

	boolean existsByDocumentTypeAndDocumentNumber(DocumentType documentType, String documentNumber);

	Optional<UserPrivateData> findByDocumentTypeAndDocumentNumber(DocumentType documentType, String documentNumber);

}
