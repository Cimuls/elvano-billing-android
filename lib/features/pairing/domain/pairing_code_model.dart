import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/utils/json_converters.dart';
enum PairingStatus { waiting, paired, expired;
 String get value=>name.toUpperCase();
 static PairingStatus fromValue(dynamic v)=>PairingStatus.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>PairingStatus.waiting);
}
class PairingCodeModel extends Equatable {
 const PairingCodeModel({required this.code,this.tvUid,required this.rentalId,required this.status,required this.expiresAtMs,required this.deviceId,required this.createdAtMs});
 final String code; final String? tvUid; final String rentalId; final PairingStatus status; final int expiresAtMs; final String deviceId; final int createdAtMs;
 factory PairingCodeModel.fromMap(Map<String,dynamic> m)=>PairingCodeModel(code:m['code']?.toString()??'',tvUid:m['tvUid']?.toString(),rentalId:m['rentalId']?.toString()??'elvano_station',status:PairingStatus.fromValue(m['status']),expiresAtMs:parseEpochMs(m['expiresAtMs']??m['expiresAt']),deviceId:m['deviceId']?.toString()??'',createdAtMs:parseEpochMs(m['createdAtMs']??m['createdAt']));
 factory PairingCodeModel.fromJson(String s)=>PairingCodeModel.fromMap(parseStringMap(s));
 Map<String,dynamic> toMap()=>{'code':code,'tvUid':tvUid,'rentalId':rentalId,'status':status.value,'expiresAtMs':expiresAtMs,'deviceId':deviceId,'createdAtMs':createdAtMs};
 String toJson()=>jsonEncode(toMap());
 String toQrPayloadJson()=>jsonEncode({'v':1,'code':code,'rentalId':rentalId});
 factory PairingCodeModel.fromQrPayloadJson(String s){final m=parseStringMap(s);if(parseInt(m['v'])!=1)throw const FormatException('Unsupported pairing QR version');return PairingCodeModel(code:m['code']?.toString()??'',rentalId:m['rentalId']?.toString()??'',status:PairingStatus.waiting,expiresAtMs:0,deviceId:'',createdAtMs:0);}
 PairingCodeModel copyWith({String? code,String? tvUid,bool clearTvUid=false,String? rentalId,PairingStatus? status,int? expiresAtMs,String? deviceId,int? createdAtMs})=>PairingCodeModel(code:code??this.code,tvUid:clearTvUid?null:(tvUid??this.tvUid),rentalId:rentalId??this.rentalId,status:status??this.status,expiresAtMs:expiresAtMs??this.expiresAtMs,deviceId:deviceId??this.deviceId,createdAtMs:createdAtMs??this.createdAtMs);
 @override List<Object?> get props=>[code,tvUid,rentalId,status,expiresAtMs,deviceId,createdAtMs];
}
