package co.gymplatform.identity.infrastructure;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.identity.domain.DataPolicyAcceptance;

public interface DataPolicyAcceptanceRepository extends JpaRepository<DataPolicyAcceptance, UUID> {
}
