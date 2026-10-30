package co.gymplatform.gymmanagement.api;

import java.util.UUID;

import co.gymplatform.gymmanagement.domain.Branch;

/**
 * DTO de salida: lo UNICO que la API muestra de una sede.
 * No incluye estado ni fechas internas. Si mañana la entidad
 * gana un campo sensible, no se expondra por accidente.
 */
public record BranchResponse(
		UUID id,
		String name,
		String slug,
		String address,
		String city,
		String phone) {

	public static BranchResponse from(Branch branch) {
		return new BranchResponse(
				branch.getId(),
				branch.getName(),
				branch.getSlug(),
				branch.getAddress(),
				branch.getCity(),
				branch.getPhone());
	}

}
