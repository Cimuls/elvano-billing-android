abstract final class ElvanoConstants {
  static const rentalId = 'elvano_station';
  static const defaultTariffsPerHour = <String, int>{
    'PS3': 5000,
    'PS4': 7000,
    'STEAM_DECK': 7000,
  };
  static const defaultStations = <Map<String, String>>[
    {'deviceId': 'station_01', 'name': 'Station 01', 'console': 'PS3'},
    {'deviceId': 'station_02', 'name': 'Station 02', 'console': 'PS4'},
    {'deviceId': 'station_03', 'name': 'Station 03', 'console': 'PS4'},
    {'deviceId': 'station_04', 'name': 'Station 04', 'console': 'PS3'},
    {'deviceId': 'station_05', 'name': 'Station 05', 'console': 'STEAM_DECK'},
    {'deviceId': 'station_06', 'name': 'Station 06', 'console': 'STEAM_DECK'},
  ];
}
