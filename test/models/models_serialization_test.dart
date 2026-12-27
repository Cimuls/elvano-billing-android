import 'package:flutter_test/flutter_test.dart';
import 'package:cloud_firestore/cloud_firestore.dart';
import 'package:elvano_billing/features/auth/domain/user_model.dart';
import 'package:elvano_billing/features/devices/domain/device_model.dart';
import 'package:elvano_billing/features/devices/domain/device_presence_model.dart';
import 'package:elvano_billing/features/sessions/domain/session_model.dart';
import 'package:elvano_billing/features/payments/domain/transaction_model.dart';
import 'package:elvano_billing/features/pairing/domain/pairing_code_model.dart';
import 'package:elvano_billing/features/sessions/domain/tv_command_model.dart';
import 'package:elvano_billing/features/sessions/domain/live_session_state_model.dart';
import 'package:elvano_billing/features/alerts/domain/tv_alert_model.dart';
import 'package:elvano_billing/core/models/sync_status.dart';
import 'package:elvano_billing/core/utils/json_converters.dart';

void main() {
  test('JSON converters accept epoch, ISO and Timestamp values', () {
    expect(parseEpochMs(1700000000000),1700000000000);
    expect(parseEpochMs('2023-11-14T22:13:20.000Z'),1700000000000);
    expect(parseNullableEpochMs(Timestamp.fromDate(DateTime.fromMillisecondsSinceEpoch(1700000000000, isUtc:true))),1700000000000);
    expect(parseInt('42'),42);
    expect(parseBool('true'),isTrue);
  });

  test('UserModel round trips and enum fallback', () {
    const value = UserModel(uid:'u1',rentalId:'elvano_station',name:'Owner',email:'owner@example.test',role:UserRole.owner,pinHash:'salt:hash',createdAtMs:1700000000000);
    expect(UserModel.fromMap(value.toMap()), value);
    expect(UserModel.fromJson(value.toJson()), value);
    expect(UserRole.fromValue('not-a-role'), UserRole.cashier);
    expect(value.copyWith(clearPinHash:true).pinHash, isNull);
  });

  test('DeviceModel round trips and nullable clear', () {
    const value = DeviceModel(deviceId:'station_01',rentalId:'elvano_station',name:'Station 01',consoleType:ConsoleType.ps3,hourlyRate:5000,boundTvUid:'tv1',isPaired:true,pairedAtMs:1700000000000,currentSessionId:'s1',isOnline:true,lastSeenAtMs:1700000000000,promoBannerText:'WELCOME',updatedAtMs:1700000000000);
    expect(DeviceModel.fromMap(value.toMap()), value);
    expect(DeviceModel.fromJson(value.toJson()), value);
    expect(value.copyWith(clearCurrentSessionId:true,clearBoundTvUid:true).currentSessionId,isNull);
    expect(ConsoleType.fromValue('STEAM_DECK'),ConsoleType.steamDeck);
    expect(DeviceModel.fromMap({...value.toMap(),'updatedAtMs':Timestamp.fromDate(DateTime.fromMillisecondsSinceEpoch(1700000000000, isUtc: true))}).updatedAtMs,1700000000000);
  });

  test('SessionModel round trips, nested alert map, and nullable clear', () {
    const value = SessionModel(sessionId:'s1',rentalId:'elvano_station',deviceId:'station_01',cashierId:'cash1',customerName:'Guest',status:SessionStatus.active,hourlyRateSnapshot:5000,durationMinutes:60,startedAtMs:1700000000000,expectedEndAtMs:1700003600000,pausedAtMs:1700001000000,totalPausedMs:0,totalBill:5000,paidAmount:1000,paymentStatus:PaymentStatus.partial,alertsTriggered:AlertsTriggered(warn5m:true),version:2,syncStatus:SyncStatus.synced,updatedAtMs:1700000000000);
    expect(SessionModel.fromMap(value.toMap()),value);
    expect(SessionModel.fromJson(value.toJson()),value);
    expect(AlertsTriggered.fromJson(value.alertsTriggered.toJson()),value.alertsTriggered);
    expect(value.copyWith(clearPausedAt:true).pausedAtMs,isNull);
    expect(SessionStatus.fromValue('unknown'),SessionStatus.active);
  });

  test('TransactionModel round trips and optional clear', () {
    const value = TransactionModel(transactionId:'tx1',localIdempotencyKey:'idem1',rentalId:'elvano_station',sessionId:'s1',deviceId:'station_01',cashierId:'cash1',type:TransactionType.initial,addedMinutes:60,amount:5000,paymentMethod:PaymentMethod.cash,createdAtMs:1700000000000,updatedAtMs:1700000000000,syncStatus:SyncStatus.synced);
    expect(TransactionModel.fromMap(value.toMap()),value);
    expect(TransactionModel.fromJson(value.toJson()),value);
    expect(value.copyWith(clearNotes:true,clearCreatedAt:true).createdAtMs,isNull);
    expect(TransactionStatus.fromValue('VOID'),TransactionStatus.voided);
  });

  test('PairingCodeModel QR payload contract and serialization', () {
    const value = PairingCodeModel(code:'AB23CD',tvUid:'tv1',rentalId:'elvano_station',status:PairingStatus.waiting,expiresAtMs:1700000300000,deviceId:'station_01',createdAtMs:1700000000000);
    expect(PairingCodeModel.fromMap(value.toMap()),value);
    expect(PairingCodeModel.fromJson(value.toJson()),value);
    expect(PairingCodeModel.fromQrPayloadJson(value.toQrPayloadJson()).code,value.code);
    expect(PairingCodeModel.fromQrPayloadJson(value.toQrPayloadJson()).rentalId,'elvano_station');
  });

  test('TV command model round trips', () {
    const value = TvCommandModel(commandId:'c1',deviceId:'station_01',type:TvCommandType.setPaymentStatus,idempotencyKey:'i1',status:TvCommandStatus.acked,payload:{'paymentStatus':'PAID'},createdAtMs:1700000000000,ackedAtMs:1700000000100,createdBy:'cash1');
    expect(TvCommandModel.fromMap(value.toMap()),value);
    expect(TvCommandModel.fromJson(value.toJson()),value);
    expect(value.copyWith(clearAckedAt:true).ackedAtMs,isNull);
    expect(TvCommandType.fromValue('UPDATE_PROMO'),TvCommandType.updatePromo);
  });

  test('Live state, presence, and alert models round trip', () {
    const live = LiveSessionStateModel(deviceId:'station_01',sessionId:'s1',status:'ACTIVE',remainingMs:30000,expectedEndAtMs:1700000030000,totalBill:5000,paidAmount:0,paymentStatus:'UNPAID',promoBannerText:'PLAY',version:1,updatedAtMs:1700000000000);
    expect(LiveSessionStateModel.fromMap(live.toMap()),live);
    expect(LiveSessionStateModel.fromJson(live.toJson()),live);
    expect(live.copyWith(clearSessionId:true).sessionId,isNull);

    const presence = DevicePresenceModel(deviceId:'station_01',isOnline:true,lastSeenAtMs:1700000000000,appVersion:'1.0');
    expect(DevicePresenceModel.fromMap(presence.toMap()),presence);
    expect(DevicePresenceModel.fromJson(presence.toJson()),presence);

    const alert = TvAlertModel(alertId:'a1',rentalId:'elvano_station',deviceId:'station_01',sessionId:'s1',type:TvAlertType.warn5m,message:'Five minutes',createdAtMs:1700000000000);
    expect(TvAlertModel.fromMap(alert.toMap()),alert);
    expect(TvAlertModel.fromJson(alert.toJson()),alert);
    expect(alert.copyWith(clearSessionId:true).sessionId,isNull);
    expect(TvAlertType.fromValue('WARN_1M'),TvAlertType.warn1m);
  });
}
