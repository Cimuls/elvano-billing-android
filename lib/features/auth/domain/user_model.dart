import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/utils/json_converters.dart';

enum UserRole { owner, cashier;
  String get value => name.toUpperCase();
  static UserRole fromValue(dynamic v) => UserRole.values.firstWhere((e) => e.value == v.toString().toUpperCase(), orElse: () => UserRole.cashier);
}

class UserModel extends Equatable {
  const UserModel({required this.uid, required this.rentalId, required this.name, required this.email, required this.role, this.pinHash, this.isActive = false, required this.createdAtMs});
  final String uid, rentalId, name, email;
  final UserRole role;
  final String? pinHash;
  final bool isActive;
  final int createdAtMs;

  factory UserModel.fromMap(Map<String, dynamic> m) => UserModel(
    uid: m['uid']?.toString() ?? '',
    rentalId: m['rentalId']?.toString() ?? 'elvano_station',
    name: m['name']?.toString() ?? m['displayName']?.toString() ?? '',
    email: m['email']?.toString() ?? '',
    role: UserRole.fromValue(m['role']),
    pinHash: m['pinHash']?.toString(),
    isActive: parseBool(m['isActive'], fallback: false),
    createdAtMs: parseEpochMs(m['createdAtMs'] ?? m['createdAt']),
  );
  factory UserModel.fromJson(String s) => UserModel.fromMap(parseStringMap(s));
  Map<String, dynamic> toMap() => {'uid':uid,'rentalId':rentalId,'name':name,'email':email,'role':role.value,'pinHash':pinHash,'isActive':isActive,'createdAtMs':createdAtMs};
  String toJson() => jsonEncode(toMap());
  UserModel copyWith({String? uid,String? rentalId,String? name,String? email,UserRole? role,String? pinHash,bool clearPinHash=false,bool? isActive,int? createdAtMs}) => UserModel(
    uid:uid??this.uid,rentalId:rentalId??this.rentalId,name:name??this.name,email:email??this.email,
    role:role??this.role,pinHash:clearPinHash?null:(pinHash??this.pinHash),isActive:isActive??this.isActive,createdAtMs:createdAtMs??this.createdAtMs,
  );
  @override List<Object?> get props => [uid,rentalId,name,email,role,pinHash,isActive,createdAtMs];
}
