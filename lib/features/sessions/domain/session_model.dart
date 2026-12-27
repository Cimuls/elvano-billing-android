import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/models/sync_status.dart';
import '../../../core/utils/json_converters.dart';

enum SessionStatus { active, paused, expired, completed, cancelled;
 String get value=>name.toUpperCase();
 static SessionStatus fromValue(dynamic v)=>SessionStatus.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>SessionStatus.active);
}
enum PaymentStatus { unpaid, partial, paid;
 String get value=>name.toUpperCase();
 static PaymentStatus fromValue(dynamic v)=>PaymentStatus.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>PaymentStatus.unpaid);
}
class AlertsTriggered extends Equatable {
 const AlertsTriggered({this.warn5m=false,this.warn1m=false,this.timeUp=false});
 final bool warn5m,warn1m,timeUp;
 factory AlertsTriggered.fromMap(Map<String,dynamic> m)=>AlertsTriggered(warn5m:parseBool(m['warn5m']),warn1m:parseBool(m['warn1m']),timeUp:parseBool(m['timeUp']));
 factory AlertsTriggered.fromJson(String source)=>AlertsTriggered.fromMap(parseStringMap(source));
 Map<String,dynamic> toMap()=>{'warn5m':warn5m,'warn1m':warn1m,'timeUp':timeUp};
 String toJson()=>jsonEncode(toMap());
 AlertsTriggered copyWith({bool? warn5m,bool? warn1m,bool? timeUp})=>AlertsTriggered(warn5m:warn5m??this.warn5m,warn1m:warn1m??this.warn1m,timeUp:timeUp??this.timeUp);
 @override List<Object?> get props=>[warn5m,warn1m,timeUp];
}
class SessionModel extends Equatable {
 const SessionModel({required this.sessionId,required this.rentalId,required this.deviceId,required this.cashierId,this.customerName='',required this.status,required this.hourlyRateSnapshot,required this.durationMinutes,required this.startedAtMs,required this.expectedEndAtMs,this.pausedAtMs,this.totalPausedMs=0,required this.totalBill,this.paidAmount=0,required this.paymentStatus,this.alertsTriggered=const AlertsTriggered(),this.version=1,this.syncStatus=SyncStatus.pending,required this.updatedAtMs});
 final String sessionId,rentalId,deviceId,cashierId,customerName; final SessionStatus status; final int hourlyRateSnapshot,durationMinutes,startedAtMs,expectedEndAtMs; final int? pausedAtMs; final int totalPausedMs,totalBill,paidAmount; final PaymentStatus paymentStatus; final AlertsTriggered alertsTriggered; final int version; final SyncStatus syncStatus; final int updatedAtMs;
 factory SessionModel.fromMap(Map<String,dynamic> m)=>SessionModel(sessionId:m['sessionId']?.toString()??'',rentalId:m['rentalId']?.toString()??'elvano_station',deviceId:m['deviceId']?.toString()??'',cashierId:(m['cashierId']??m['cashierUid'])?.toString()??'',customerName:m['customerName']?.toString()??'',status:SessionStatus.fromValue(m['status']),hourlyRateSnapshot:parseInt(m['hourlyRateSnapshot']),durationMinutes:parseInt(m['durationMinutes']),startedAtMs:parseEpochMs(m['startedAtMs']??m['startedAt']),expectedEndAtMs:parseEpochMs(m['expectedEndAtMs']??m['expectedEndAt']),pausedAtMs:parseNullableEpochMs(m['pausedAtMs']??m['pausedAt']),totalPausedMs:parseInt(m['totalPausedMs']),totalBill:parseInt(m['totalBill']),paidAmount:parseInt(m['paidAmount']),paymentStatus:PaymentStatus.fromValue(m['paymentStatus']),alertsTriggered:AlertsTriggered.fromMap(parseStringMap(m['alertsTriggered'])),version:parseInt(m['version'],fallback:1),syncStatus:SyncStatus.values.firstWhere((e)=>e.value==(m['syncStatus']??'PENDING').toString().toUpperCase(),orElse:()=>SyncStatus.pending),updatedAtMs:parseEpochMs(m['updatedAtMs']??m['updatedAt']));
 factory SessionModel.fromJson(String s)=>SessionModel.fromMap(parseStringMap(s));
 Map<String,dynamic> toMap()=>{'sessionId':sessionId,'rentalId':rentalId,'deviceId':deviceId,'cashierId':cashierId,'customerName':customerName,'status':status.value,'hourlyRateSnapshot':hourlyRateSnapshot,'durationMinutes':durationMinutes,'startedAtMs':startedAtMs,'expectedEndAtMs':expectedEndAtMs,'pausedAtMs':pausedAtMs,'totalPausedMs':totalPausedMs,'totalBill':totalBill,'paidAmount':paidAmount,'paymentStatus':paymentStatus.value,'alertsTriggered':alertsTriggered.toMap(),'version':version,'syncStatus':syncStatus.value,'updatedAtMs':updatedAtMs};
 String toJson()=>jsonEncode(toMap());
 SessionModel copyWith({String? sessionId,String? rentalId,String? deviceId,String? cashierId,String? customerName,SessionStatus? status,int? hourlyRateSnapshot,int? durationMinutes,int? startedAtMs,int? expectedEndAtMs,int? pausedAtMs,bool clearPausedAt=false,int? totalPausedMs,int? totalBill,int? paidAmount,PaymentStatus? paymentStatus,AlertsTriggered? alertsTriggered,int? version,SyncStatus? syncStatus,int? updatedAtMs})=>SessionModel(sessionId:sessionId??this.sessionId,rentalId:rentalId??this.rentalId,deviceId:deviceId??this.deviceId,cashierId:cashierId??this.cashierId,customerName:customerName??this.customerName,status:status??this.status,hourlyRateSnapshot:hourlyRateSnapshot??this.hourlyRateSnapshot,durationMinutes:durationMinutes??this.durationMinutes,startedAtMs:startedAtMs??this.startedAtMs,expectedEndAtMs:expectedEndAtMs??this.expectedEndAtMs,pausedAtMs:clearPausedAt?null:(pausedAtMs??this.pausedAtMs),totalPausedMs:totalPausedMs??this.totalPausedMs,totalBill:totalBill??this.totalBill,paidAmount:paidAmount??this.paidAmount,paymentStatus:paymentStatus??this.paymentStatus,alertsTriggered:alertsTriggered??this.alertsTriggered,version:version??this.version,syncStatus:syncStatus??this.syncStatus,updatedAtMs:updatedAtMs??this.updatedAtMs);
 @override List<Object?> get props=>[sessionId,rentalId,deviceId,cashierId,customerName,status,hourlyRateSnapshot,durationMinutes,startedAtMs,expectedEndAtMs,pausedAtMs,totalPausedMs,totalBill,paidAmount,paymentStatus,alertsTriggered,version,syncStatus,updatedAtMs];
}
