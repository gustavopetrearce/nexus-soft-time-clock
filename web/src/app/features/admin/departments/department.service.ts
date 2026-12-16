import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../../environments/environment';
import { Department, DepartmentCandidate, DepartmentPerson, DepartmentRequest } from './department.models';

/** Cliente REST de departamentos (V46). Requiere `department:manage`. */
@Injectable({ providedIn: 'root' })
export class DepartmentService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/departments`;

  list(): Observable<Department[]> {
    return this.http.get<Department[]>(this.base);
  }

  get(id: string): Observable<Department> {
    return this.http.get<Department>(`${this.base}/${id}`);
  }

  create(request: DepartmentRequest): Observable<Department> {
    return this.http.post<Department>(this.base, request);
  }

  update(id: string, request: DepartmentRequest): Observable<Department> {
    return this.http.put<Department>(`${this.base}/${id}`, request);
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}`);
  }

  members(id: string): Observable<DepartmentPerson[]> {
    return this.http.get<DepartmentPerson[]>(`${this.base}/${id}/members`);
  }

  /** Reemplaza el personal; quien estaba en otro departamento se mueve a este. */
  replaceMembers(id: string, userIds: string[]): Observable<DepartmentPerson[]> {
    return this.http.put<DepartmentPerson[]>(`${this.base}/${id}/members`, { userIds });
  }

  /** Todo el personal activo con su departamento y centro, para asignar en lote. */
  candidates(): Observable<DepartmentCandidate[]> {
    return this.http.get<DepartmentCandidate[]>(`${this.base}/candidates`);
  }

  supervisorOptions(): Observable<DepartmentPerson[]> {
    return this.http.get<DepartmentPerson[]>(`${this.base}/supervisor-options`);
  }
}
