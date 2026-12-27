import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/utils/json_converters.dart';
class DevicePresenceModel extends Equatable {
 const DevicePresenceModel({required this.deviceId,required this.isOnline,required this.lastSeenAtMs,this.appVersion='' });
 final String deviceId; final bool isOnline; final int lastSeenAtMs; final String appVersion;
 factory DevicePresenceModel.fromMap(Map<String,dynamic> m)=>DevicePresenceModel(deviceId:m['deviceId']?.toString()??'',isOnline:parseBool(m['isOnline']),lastSeenAtMs:parseEpochMs(m['lastSeenAtMs']??m['lastSeenAt']),appVersion:m['appVersion']?.toString()??'');
 factory DevicePresenceModel.fromJson(String s)=>DevicePresenceModel.fromMap(parseStringMap(s));
 Map<String,dynamic> toMap()=>{'deviceId':deviceId,'isOnline':isOnline,'lastSeenAtMs':lastSeenAtMs,'appVersion':appVersion};
 String toJson()=>jsonEncode(toMap());
 DevicePresenceModel copyWith({String? deviceId,bool? isOnline,int? lastSeenAtMs,String? appVersion})=>DevicePresenceModel(deviceId:deviceId??this.deviceId,isOnline:isOnline??this.isOnline,lastSeenAtMs:lastSeenAtMs??this.lastSeenAtMs,appVersion:appVersion??this.appVersion);
 @override List<Object?> get props=>[deviceId,isOnline,lastSeenAtMs,appVersion];
}
