import 'dart:convert';

import 'package:http/http.dart' as http;

import '../models/user_profile.dart';

class ProfileApiException implements Exception {
  const ProfileApiException(this.statusCode);
  final int statusCode;

  String get message => switch (statusCode) {
    401 => 'Sesiunea nu mai este validă. Autentifică-te din nou.',
    403 => 'Contul nu are un rol SnapQuest acceptat.',
    404 => 'Profilul nu este încă disponibil. Încearcă din nou.',
    503 => 'Serviciul de profil este temporar indisponibil.',
    _ => 'Profilul nu a putut fi încărcat. Încearcă din nou.',
  };
}

class ProfileApi {
  ProfileApi({required Uri baseUri, required this.client})
    : _profileUri = baseUri.resolve('/api/v1/users/me');

  final http.Client client;
  final Uri _profileUri;

  Future<UserProfile> initialize(String accessToken) =>
      _request('PUT', accessToken);
  Future<UserProfile> getCurrent(String accessToken) =>
      _request('GET', accessToken);

  Future<UserProfile> _request(String method, String accessToken) async {
    final request = http.Request(method, _profileUri)
      ..headers.addAll({
        'Accept': 'application/json',
        'Authorization': 'Bearer $accessToken',
      });
    final response = await http.Response.fromStream(
      await client.send(request).timeout(const Duration(seconds: 15)),
    ).timeout(const Duration(seconds: 15));
    if (response.statusCode != 200) {
      throw ProfileApiException(response.statusCode);
    }
    try {
      return UserProfile.fromJson(
        jsonDecode(response.body) as Map<String, dynamic>,
      );
    } catch (_) {
      // Do not surface raw responses, headers, or authentication values.
      throw const ProfileApiException(500);
    }
  }

  void close() => client.close();
}
