import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/utils/json_converters.dart';

enum ConsoleType { ps3, ps4, steamDeck;
  String get value => this==ConsoleType.steamDeck?'STEAM_DECK':name.toUpperCase();
  static ConsoleType fromValue(dynamic v)=>ConsoleType.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>ConsoleType.ps3);
}
class DeviceModel extends Equatable {
 const DeviceModel({required this.deviceId,required this.rentalId,required this.name,required this.consoleType,required this.hourlyRate,this.boundTvUid,this.isPaired=false,this.pairedAtMs,this.currentSessionId,this.isOnline=false,this.lastSeenAtMs,this.promoBannerText='',required this.updatedAtMs});
 final String deviceId,rentalId,name; final ConsoleType consoleType; final int hourlyRate; final String? boundTvUid; final bool isPaired; final int? pairedAtMs; final String? currentSessionId; final bool isOnline; final int? lastSeenAtMs; final String promoBannerText; final int updatedAtMs;
 factory DeviceModel.fromMap(Map<String,dynamic> m)=>DeviceModel(deviceId:m['deviceId']?.toString()??'',rentalId:m['rentalId']?.toString()??'elvano_station',name:m['name']?.toString()??m['displayName']?.toString()??'',consoleType:ConsoleType.fromValue(m['consoleType']??m['consoleTypeSnapshot']),hourlyRate:parseInt(m['hourlyRate']),boundTvUid:m['boundTvUid']?.toString(),isPaired:parseBool(m['isPaired'],fallback:false),pairedAtMs:parseNullableEpochMs(m['pairedAtMs']??m['pairedAt']),currentSessionId:m['currentSessionId']?.toString(),isOnline:parseBool(m['isOnline']),lastSeenAtMs:parseNullableEpochMs(m['lastSeenAtMs']??m['lastSeenAt']),promoBannerText:m['promoBannerText']?.toString()??'',updatedAtMs:parseEpochMs(m['updatedAtMs']??m['updatedAt']));
 factory DeviceModel.fromJson(String s)=>DeviceModel.fromMap(parseStringMap(s));
 Map<String,dynamic> toMap()=>{'deviceId':deviceId,'rentalId':rentalId,'name':name,'consoleType':consoleType.value,'hourlyRate':hourlyRate,'boundTvUid':boundTvUid,'isPaired':isPaired,'pairedAtMs':pairedAtMs,'currentSessionId':currentSessionId,'isOnline':isOnline,'lastSeenAtMs':lastSeenAtMs,'promoBannerText':promoBannerText,'updatedAtMs':updatedAtMs};
 String toJson()=>jsonEncode(toMap());
 DeviceModel copyWith({String? deviceId,String? rentalId,String? name,ConsoleType? consoleType,int? hourlyRate,String? boundTvUid,bool clearBoundTvUid=false,bool? isPaired,int? pairedAtMs,bool clearPairedAt=false,String? currentSessionId,bool clearCurrentSessionId=false,bool? isOnline,int? lastSeenAtMs,bool clearLastSeenAt=false,String? promoBannerText,int? updatedAtMs})=>DeviceModel(deviceId:deviceId??this.deviceId,rentalId:rentalId??this.rentalId,name:name??this.name,consoleType:consoleType??this.consoleType,hourlyRate:hourlyRate??this.hourlyRate,boundTvUid:clearBoundTvUid?null:(boundTvUid??this.boundTvUid),isPaired:isPaired??this.isPaired,pairedAtMs:clearPairedAt?null:(pairedAtMs??this.pairedAtMs),currentSessionId:clearCurrentSessionId?null:(currentSessionId??this.currentSessionId),isOnline:isOnline??this.isOnline,lastSeenAtMs:clearLastSeenAt?null:(lastSeenAtMs??this.lastSeenAtMs),promoBannerText:promoBannerText??this.promoBannerText,updatedAtMs:updatedAtMs??this.updatedAtMs);
 @override List<Object?> get props=>[deviceId,rentalId,name,consoleType,hourlyRate,boundTvUid,isPaired,pairedAtMs,currentSessionId,isOnline,lastSeenAtMs,promoBannerText,updatedAtMs];
}
