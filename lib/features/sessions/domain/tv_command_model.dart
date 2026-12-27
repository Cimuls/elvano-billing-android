import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/utils/json_converters.dart';
enum TvCommandType { start, extend, pause, resume, stop, setPaymentStatus, updatePromo, resetPairing;
 String get value=>switch(this){TvCommandType.setPaymentStatus=>'SET_PAYMENT_STATUS',TvCommandType.updatePromo=>'UPDATE_PROMO',TvCommandType.resetPairing=>'RESET_PAIRING',_=>name.toUpperCase()};
 static TvCommandType fromValue(dynamic v)=>TvCommandType.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>TvCommandType.start);
}
enum TvCommandStatus { pending, acked, failed;
 String get value=>name.toUpperCase();
 static TvCommandStatus fromValue(dynamic v)=>TvCommandStatus.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>TvCommandStatus.pending);
}
class TvCommandModel extends Equatable {
 const TvCommandModel({required this.commandId,required this.deviceId,required this.type,required this.idempotencyKey,this.status=TvCommandStatus.pending,this.payload=const {},required this.createdAtMs,this.ackedAtMs,this.errorMessage,this.createdBy});
 final String commandId,deviceId; final TvCommandType type; final String idempotencyKey; final TvCommandStatus status; final Map<String,dynamic> payload; final int createdAtMs; final int? ackedAtMs; final String? errorMessage,createdBy;
 factory TvCommandModel.fromMap(Map<String,dynamic> m)=>TvCommandModel(commandId:m['commandId']?.toString()??'',deviceId:m['deviceId']?.toString()??'',type:TvCommandType.fromValue(m['type']),idempotencyKey:m['idempotencyKey']?.toString()??'',status:TvCommandStatus.fromValue(m['status']),payload:parseStringMap(m['payload']),createdAtMs:parseEpochMs(m['createdAtMs']??m['createdAt']),ackedAtMs:parseNullableEpochMs(m['ackedAtMs']??m['ackedAt']),errorMessage:m['errorMessage']?.toString(),createdBy:m['createdBy']?.toString());
 factory TvCommandModel.fromJson(String s)=>TvCommandModel.fromMap(parseStringMap(s));
 Map<String,dynamic> toMap()=>{'commandId':commandId,'deviceId':deviceId,'type':type.value,'idempotencyKey':idempotencyKey,'status':status.value,'payload':payload,'createdAtMs':createdAtMs,'ackedAtMs':ackedAtMs,'errorMessage':errorMessage,'createdBy':createdBy};
 String toJson()=>jsonEncode(toMap());
 TvCommandModel copyWith({String? commandId,String? deviceId,TvCommandType? type,String? idempotencyKey,TvCommandStatus? status,Map<String,dynamic>? payload,int? createdAtMs,int? ackedAtMs,bool clearAckedAt=false,String? errorMessage,bool clearErrorMessage=false,String? createdBy,bool clearCreatedBy=false})=>TvCommandModel(commandId:commandId??this.commandId,deviceId:deviceId??this.deviceId,type:type??this.type,idempotencyKey:idempotencyKey??this.idempotencyKey,status:status??this.status,payload:payload??this.payload,createdAtMs:createdAtMs??this.createdAtMs,ackedAtMs:clearAckedAt?null:(ackedAtMs??this.ackedAtMs),errorMessage:clearErrorMessage?null:(errorMessage??this.errorMessage),createdBy:clearCreatedBy?null:(createdBy??this.createdBy));
 @override List<Object?> get props=>[commandId,deviceId,type,idempotencyKey,status,payload,createdAtMs,ackedAtMs,errorMessage,createdBy];
}
