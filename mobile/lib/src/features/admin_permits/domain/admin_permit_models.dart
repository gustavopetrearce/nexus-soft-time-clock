import '../../permits/domain/permit_models.dart';

/// Solicitud de permiso en la bandeja de aprobación: el permiso más quién lo pidió.
class AdminPermit {
  const AdminPermit({required this.permit, required this.userName, this.userId, this.employeeCode});

  final MyPermit permit;
  final String? userId;
  final String userName;
  final String? employeeCode;

  String get id => permit.id;
  bool get isPending => permit.status == 'PENDING';

  factory AdminPermit.fromJson(Map<String, dynamic> j) => AdminPermit(
        permit: MyPermit.fromJson(j),
        userId: j['userId'] as String?,
        userName: (j['userName'] as String?)?.trim().isNotEmpty == true ? j['userName'] as String : '—',
        employeeCode: j['employeeCode'] as String?,
      );
}

class PagedPermits {
  const PagedPermits({required this.content, required this.page, required this.totalElements});

  final List<AdminPermit> content;
  final int page;
  final int totalElements;

  factory PagedPermits.fromJson(Map<String, dynamic> j) => PagedPermits(
        content: (j['content'] as List<dynamic>? ?? const [])
            .cast<Map<String, dynamic>>()
            .map(AdminPermit.fromJson)
            .toList(),
        page: (j['page'] as num?)?.toInt() ?? 0,
        totalElements: (j['totalElements'] as num?)?.toInt() ?? 0,
      );
}
