import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/utils/json_converters.dart';
enum TvAlertType { warn5m, warn1m, timeUp, tvOffline;
 String get value=>switch(this){TvAlertType.warn5m=>'WARN_5M',TvAlertType.warn1m=>'WARN_1M',TvAlertType.timeUp=>'TIME_UP',TvAlertType.tvOffline=>'TV_OFFLINE'};
 static TvAlertType fromValue(dynamic v)=>TvAlertType.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>TvAlertType.tvOffline);
}
class TvAlertModel extends Equatable {
 const TvAlertModel({required this.alertId,required this.rentalId,required this.deviceId,this.sessionId,required this.type,this.message='',required this.createdAtMs,this.isRead=false,this.acknowledgedBy});
 final String alertId,rentalId,deviceId; final String? sessionId; final TvAlertType type; final String message; final int createdAtMs; final bool isRead; final String? acknowledgedBy;
 factory TvAlertModel.fromMap(Map<String,dynamic> m)=>TvAlertModel(alertId:m['alertId']?.toString()??'',rentalId:m['rentalId']?.toString()??'elvano_station',deviceId:m['deviceId']?.toString()??'',sessionId:m['sessionId']?.toString(),type:TvAlertType.fromValue(m['type']),message:m['message']?.toString()??'',createdAtMs:parseEpochMs(m['createdAtMs']??m['createdAt']),isRead:parseBool(m['isRead']),acknowledgedBy:m['acknowledgedBy']?.toString());
 factory TvAlertModel.fromJson(String s)=>TvAlertModel.fromMap(parseStringMap(s));
 Map<String,dynamic> toMap()=>{'alertId':alertId,'rentalId':rentalId,'deviceId':deviceId,'sessionId':sessionId,'type':type.value,'message':message,'createdAtMs':createdAtMs,'isRead':isRead,'acknowledgedBy':acknowledgedBy};
 String toJson()=>jsonEncode(toMap());
 TvAlertModel copyWith({String? alertId,String? rentalId,String? deviceId,String? sessionId,bool clearSessionId=false,TvAlertType? type,String? message,int? createdAtMs,bool? isRead,String? acknowledgedBy,bool clearAcknowledgedBy=false})=>TvAlertModel(alertId:alertId??this.alertId,rentalId:rentalId??this.rentalId,deviceId:deviceId??this.deviceId,sessionId:clearSessionId?null:(sessionId??this.sessionId),type:type??this.type,message:message??this.message,createdAtMs:createdAtMs??this.createdAtMs,isRead:isRead??this.isRead,acknowledgedBy:clearAcknowledgedBy?null:(acknowledgedBy??this.acknowledgedBy));
 @override List<Object?> get props=>[alertId,rentalId,deviceId,sessionId,type,message,createdAtMs,isRead,acknowledgedBy];
}
