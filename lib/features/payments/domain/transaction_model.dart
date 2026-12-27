import 'dart:convert';
import 'package:equatable/equatable.dart';
import '../../../core/models/sync_status.dart';
import '../../../core/utils/json_converters.dart';

enum TransactionType { initial, extend, settlement, refund;
 String get value=>name.toUpperCase();
 static TransactionType fromValue(dynamic v)=>TransactionType.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>TransactionType.initial);
}
enum PaymentMethod { cash, transfer, qris;
 String get value=>name.toUpperCase();
 static PaymentMethod fromValue(dynamic v)=>PaymentMethod.values.firstWhere((e)=>e.value==v.toString().toUpperCase(),orElse:()=>PaymentMethod.cash);
}
enum TransactionStatus { paid, voided;
 String get value=>this==TransactionStatus.voided?'VOID':'PAID';
 static TransactionStatus fromValue(dynamic v)=>v.toString().toUpperCase()=='PAID'?TransactionStatus.paid:TransactionStatus.voided;
}
class TransactionModel extends Equatable {
 const TransactionModel({required this.transactionId,required this.localIdempotencyKey,required this.rentalId,required this.sessionId,required this.deviceId,required this.cashierId,required this.type,required this.addedMinutes,required this.amount,required this.paymentMethod,this.status=TransactionStatus.paid,this.notes,this.createdAtMs,required this.updatedAtMs,this.syncStatus=SyncStatus.pending});
 final String transactionId,localIdempotencyKey,rentalId,sessionId,deviceId,cashierId; final TransactionType type; final int addedMinutes,amount; final PaymentMethod paymentMethod; final TransactionStatus status; final String? notes; final int? createdAtMs; final int updatedAtMs; final SyncStatus syncStatus;
 factory TransactionModel.fromMap(Map<String,dynamic> m)=>TransactionModel(transactionId:m['transactionId']?.toString()??m['txId']?.toString()??'',localIdempotencyKey:m['localIdempotencyKey']?.toString()??'',rentalId:m['rentalId']?.toString()??'elvano_station',sessionId:m['sessionId']?.toString()??'',deviceId:m['deviceId']?.toString()??'',cashierId:(m['cashierId']??m['actorUid'])?.toString()??'',type:TransactionType.fromValue(m['type']),addedMinutes:parseInt(m['addedMinutes']),amount:parseInt(m['amount']),paymentMethod:PaymentMethod.fromValue(m['paymentMethod']),status:TransactionStatus.fromValue(m['status']),notes:(m['notes']??m['note'])?.toString(),createdAtMs:parseNullableEpochMs(m['createdAtMs']??m['createdAt']),updatedAtMs:parseEpochMs(m['updatedAtMs']??m['updatedAt']),syncStatus:SyncStatus.values.firstWhere((e)=>e.value==(m['syncStatus']??'PENDING').toString().toUpperCase(),orElse:()=>SyncStatus.pending));
 factory TransactionModel.fromJson(String s)=>TransactionModel.fromMap(parseStringMap(s));
 Map<String,dynamic> toMap()=>{'transactionId':transactionId,'localIdempotencyKey':localIdempotencyKey,'rentalId':rentalId,'sessionId':sessionId,'deviceId':deviceId,'cashierId':cashierId,'type':type.value,'addedMinutes':addedMinutes,'amount':amount,'paymentMethod':paymentMethod.value,'status':status.value,'notes':notes,'createdAtMs':createdAtMs,'updatedAtMs':updatedAtMs,'syncStatus':syncStatus.value};
 String toJson()=>jsonEncode(toMap());
 TransactionModel copyWith({String? transactionId,String? localIdempotencyKey,String? rentalId,String? sessionId,String? deviceId,String? cashierId,TransactionType? type,int? addedMinutes,int? amount,PaymentMethod? paymentMethod,TransactionStatus? status,String? notes,bool clearNotes=false,int? createdAtMs,bool clearCreatedAt=false,int? updatedAtMs,SyncStatus? syncStatus})=>TransactionModel(transactionId:transactionId??this.transactionId,localIdempotencyKey:localIdempotencyKey??this.localIdempotencyKey,rentalId:rentalId??this.rentalId,sessionId:sessionId??this.sessionId,deviceId:deviceId??this.deviceId,cashierId:cashierId??this.cashierId,type:type??this.type,addedMinutes:addedMinutes??this.addedMinutes,amount:amount??this.amount,paymentMethod:paymentMethod??this.paymentMethod,status:status??this.status,notes:clearNotes?null:(notes??this.notes),createdAtMs:clearCreatedAt?null:(createdAtMs??this.createdAtMs),updatedAtMs:updatedAtMs??this.updatedAtMs,syncStatus:syncStatus??this.syncStatus);
 @override List<Object?> get props=>[transactionId,localIdempotencyKey,rentalId,sessionId,deviceId,cashierId,type,addedMinutes,amount,paymentMethod,status,notes,createdAtMs,updatedAtMs,syncStatus];
}
