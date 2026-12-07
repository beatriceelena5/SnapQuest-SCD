import 'dart:convert';

import 'package:http/http.dart' as http;

import '../models/contest.dart';

class ContestApiException implements Exception {
  const ContestApiException(this.statusCode, [this.validationDetail]);
  final int statusCode;
  final String? validationDetail;
  String get message => switch (statusCode) {
    400 =>
      validationDetail ?? 'The contest details are invalid. Check the form.',
    401 => 'Your session is no longer valid. Log in again.',
    403 => 'Only organizers can create contests.',
    404 => 'The contest does not exist.',
    409 => 'Your organizer profile is not initialized. Return to My Profile and log in again.',
    503 => 'The contest service is temporarily unavailable.',
    _ => 'Unable to load contests. Try again.',
  };
}

class ContestApi {
  ContestApi({required this.baseUri, required this.client});
  final Uri baseUri;
  final http.Client client;

  Future<List<Contest>> list() async {
    final response = await _request('GET', '/api/v1/contests');
    try {
      return (jsonDecode(response.body) as List)
          .map((value) => Contest.fromJson(value as Map<String, dynamic>))
          .toList();
    } catch (_) {
      throw const ContestApiException(500);
    }
  }

  Future<Contest> get(String id) async => _contest(
    await _request('GET', '/api/v1/contests/${Uri.encodeComponent(id)}'),
  );

  Future<Contest> create(ContestDraft draft, String accessToken) async {
    final error = draft.validationError;
    if (error != null) throw ContestApiException(400, error);
    return _contest(
      await _request(
        'POST',
        '/api/v1/contests',
        token: accessToken,
        body: draft.toJson(),
      ),
    );
  }

  Contest _contest(http.Response response) {
    try {
      return Contest.fromJson(
        jsonDecode(response.body) as Map<String, dynamic>,
      );
    } catch (_) {
      throw const ContestApiException(500);
    }
  }

  Future<http.Response> _request(
    String method,
    String path, {
    String? token,
    Map<String, Object>? body,
  }) async {
    final request = http.Request(method, baseUri.resolve(path))
      ..headers['Accept'] = 'application/json';
    if (token != null) request.headers['Authorization'] = 'Bearer $token';
    if (body != null) {
      request.headers['Content-Type'] = 'application/json';
      request.body = jsonEncode(body);
    }
    final response = await http.Response.fromStream(
      await client.send(request).timeout(const Duration(seconds: 15)),
    ).timeout(const Duration(seconds: 15));
    if (response.statusCode != (method == 'POST' ? 201 : 200)) {
      String? detail;
      if (response.statusCode == 400 &&
          (response.headers['content-type'] ?? '').contains(
            'application/problem+json',
          )) {
        try {
          final problem = jsonDecode(response.body) as Map<String, dynamic>;
          if (problem['status'] == 400 &&
              problem['detail'] is String &&
              (problem['detail'] as String).length <= 500) {
            detail = problem['detail'] as String;
          }
        } catch (_) {
          /* Fall back to the safe message; never echo raw responses. */
        }
      }
      throw ContestApiException(response.statusCode, detail);
    }
    return response;
  }

  void close() => client.close();
}
