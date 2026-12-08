import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:material_ui/material_ui.dart';
import 'package:snapquest/app.dart';
import 'package:snapquest/auth/session_controller.dart';
import 'package:snapquest/services/profile_api.dart';

import 'helpers/fake_authentication.dart';

void main() {
  late FakeAuthentication auth;
  late SessionController controller;
  int responseStatus = 200;
  Map<String, Object?> responseBody = profileJson;

  setUp(() {
    auth = FakeAuthentication();
    responseStatus = 200;
    responseBody = profileJson;
    controller = SessionController(
      authentication: auth,
      profiles: ProfileApi(
        baseUri: Uri.parse('http://localhost:8081'),
        client: MockClient(
          (_) async => http.Response(jsonEncode(responseBody), responseStatus),
        ),
      ),
    );
  });

  tearDown(() => controller.dispose());

  testWidgets('initial state displays a loading indicator', (tester) async {
    await tester.pumpWidget(SnapQuestApp(controller: controller));
    expect(find.byType(CircularProgressIndicator), findsOneWidget);
  });

  testWidgets('Login displays the API profile; Logout returns to login', (
    tester,
  ) async {
    await controller.initialize();
    await tester.pumpWidget(SnapQuestApp(controller: controller));
    await tester.tap(find.byKey(const Key('login-button')));
    await tester.pumpAndSettle();
    expect(find.text('My Profile'), findsOneWidget);
    expect(find.text('unit-user'), findsOneWidget);
    expect(find.text('unit@example.invalid'), findsOneWidget);
    expect(find.text('participant'), findsOneWidget);
    await tester.tap(find.text('Logout'));
    await tester.pumpAndSettle();
    expect(find.text('Login'), findsNWidgets(2));
    expect(find.text('unit@example.invalid'), findsNothing);
  });

  testWidgets('403 has a readable error and retains the Logout action', (
    tester,
  ) async {
    auth.authenticated = true;
    responseStatus = 403;
    await controller.initialize();
    await tester.pumpWidget(SnapQuestApp(controller: controller));
    expect(
      find.text('Your account does not have an accepted SnapQuest role.'),
      findsOneWidget,
    );
    expect(find.text('Logout'), findsOneWidget);
    expect(find.text('Try Again'), findsOneWidget);
  });

  testWidgets('retry recovers from an authentication error', (tester) async {
    auth.initializationError = StateError('private provider diagnostic');
    await controller.initialize();
    await tester.pumpWidget(SnapQuestApp(controller: controller));
    expect(find.textContaining('private provider diagnostic'), findsNothing);
    auth.initializationError = null;
    await tester.tap(find.text('Try Again'));
    await tester.pumpAndSettle();
    expect(find.text('Login'), findsNWidgets(2));
  });

  testWidgets('optional username and email have a clear fallback', (
    tester,
  ) async {
    auth.authenticated = true;
    responseBody = {...profileJson, 'username': null, 'email': null};
    await controller.initialize();
    await tester.pumpWidget(SnapQuestApp(controller: controller));
    expect(find.text('Not available'), findsNWidgets(2));
  });
}
