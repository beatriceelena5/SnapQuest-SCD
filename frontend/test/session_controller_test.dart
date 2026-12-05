import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:snapquest/auth/session_controller.dart';
import 'package:snapquest/services/profile_api.dart';

import 'helpers/fake_authentication.dart';

void main() {
  late FakeAuthentication auth;
  late List<String> methods;
  late SessionController controller;

  setUp(() {
    auth = FakeAuthentication();
    methods = [];
    controller = SessionController(
      authentication: auth,
      profiles: ProfileApi(
        baseUri: Uri.parse('http://localhost:8081'),
        client: MockClient((request) async {
          methods.add(request.method);
          expect(request.url.path, '/api/v1/users/me');
          expect(
            request.headers['Authorization'],
            'Bearer unit-test-access-token',
          );
          expect(request.body, isEmpty);
          return http.Response(jsonEncode(profileJson), 200);
        }),
      ),
    );
  });

  tearDown(() => controller.dispose());

  test('signed-out start does not call the protected API', () async {
    await controller.initialize();
    expect(controller.phase, SessionPhase.signedOut);
    expect(methods, isEmpty);
  });

  test(
    'authenticated start initializes with PUT before reading with GET',
    () async {
      auth.authenticated = true;
      await controller.initialize();
      expect(methods, ['PUT', 'GET']);
      expect(controller.phase, SessionPhase.profile);
      expect(controller.profile?.username, 'unit-user');
      expect(controller.profile?.roles, ['participant']);
    },
  );

  test('reinitialization reuses the profile returned by the API', () async {
    auth.authenticated = true;
    await controller.initialize();
    final id = controller.profile!.id;
    await controller.initialize();
    expect(methods, ['PUT', 'GET', 'PUT', 'GET']);
    expect(controller.profile!.id, id);
  });

  test(
    'logout clears visible data and login loads the profile again',
    () async {
      await controller.initialize();
      await controller.login();
      expect(controller.phase, SessionPhase.profile);
      await controller.logout();
      expect(controller.phase, SessionPhase.signedOut);
      expect(controller.profile, isNull);
      await controller.login();
      expect(controller.profile!.id, profileJson['id']);
      expect(auth.logins, 2);
      expect(auth.logouts, 1);
    },
  );

  test(
    'authentication diagnostics are sanitized and retry can recover',
    () async {
      auth.initializationError = StateError('private provider diagnostic');
      await controller.initialize();
      expect(controller.phase, SessionPhase.error);
      expect(
        controller.errorMessage,
        isNot(contains('private provider diagnostic')),
      );
      expect(methods, isEmpty);
      auth.initializationError = null;
      await controller.initialize();
      expect(controller.phase, SessionPhase.signedOut);
    },
  );

  test('missing access token does not send an API request', () async {
    auth.authenticated = true;
    auth.token = null;
    await controller.initialize();
    expect(controller.phase, SessionPhase.error);
    expect(controller.errorMessage, contains('Sesiunea'));
    expect(methods, isEmpty);
  });

  for (final status in [401, 403, 503]) {
    test(
      'HTTP $status stops the flow before GET and exposes a safe message',
      () async {
        controller.dispose();
        auth = FakeAuthentication(authenticated: true);
        controller = SessionController(
          authentication: auth,
          profiles: ProfileApi(
            baseUri: Uri.parse('http://localhost:8081'),
            client: MockClient((request) async {
              methods.add(request.method);
              return http.Response('private response body', status);
            }),
          ),
        );
        await controller.initialize();
        expect(methods, ['PUT']);
        expect(controller.phase, SessionPhase.error);
        expect(controller.profile, isNull);
        expect(
          controller.errorMessage,
          isNot(contains('private response body')),
        );
        expect(controller.errorMessage, ProfileApiException(status).message);
      },
    );
  }

  test(
    'invalid success JSON is reported without exposing response content',
    () async {
      controller.dispose();
      controller = SessionController(
        authentication: FakeAuthentication(authenticated: true),
        profiles: ProfileApi(
          baseUri: Uri.parse('http://localhost:8081'),
          client: MockClient(
            (_) async => http.Response('private malformed data', 200),
          ),
        ),
      );
      await controller.initialize();
      expect(controller.phase, SessionPhase.error);
      expect(
        controller.errorMessage,
        isNot(contains('private malformed data')),
      );
    },
  );
}
