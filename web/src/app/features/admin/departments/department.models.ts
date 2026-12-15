export interface Department {
  id: string;
  name: string;
  supervisorId: string;
  supervisorName: string;
  memberCount: number;
}

export interface DepartmentRequest {
  name: string;
  supervisorId: string;
}

/** Persona en el personal de un departamento o candidata a supervisarlo. */
export interface DepartmentPerson {
  id: string;
  fullName: string;
  employeeCode: string | null;
  departmentId: string | null;
}
