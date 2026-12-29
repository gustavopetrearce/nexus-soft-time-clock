export interface Department {
  id: string;
  name: string;
  /** Cualquiera de ellos decide las solicitudes del personal; basta uno. */
  supervisorIds: string[];
  supervisorNames: string[];
  memberCount: number;
}

export interface DepartmentRequest {
  name: string;
  supervisorIds: string[];
}

/** Persona en el personal de un departamento o candidata a supervisarlo. */
export interface DepartmentPerson {
  id: string;
  fullName: string;
  employeeCode: string | null;
  departmentId: string | null;
}

/** Colaborador activo con su departamento y centro actuales, para elegir personal en lote. */
export interface DepartmentCandidate {
  id: string;
  fullName: string;
  employeeCode: string | null;
  departmentId: string | null;
  departmentName: string | null;
  workSiteId: string | null;
  workSiteName: string | null;
}
