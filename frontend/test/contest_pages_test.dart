import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:material_ui/material_ui.dart';
import 'package:snapquest/app.dart';
import 'package:snapquest/auth/session_controller.dart';
import 'package:snapquest/pages/contest_list_page.dart';
import 'package:snapquest/services/contest_api.dart';
import 'package:snapquest/services/profile_api.dart';

import 'contest_test.dart' show contestJson;
import 'helpers/fake_authentication.dart';

void main() {
  late SessionController session;
  late FakeAuthentication auth;
  late ContestApi api;
  late List<Map<String, Object>> contests;
  late List<String> methods;
  List<String> roles = ['organizer'];
  var status = 200;

  setUp(() {
    auth = FakeAuthentication(authenticated: true);
    roles = ['organizer'];
    contests = [];
    methods = [];
    status = 200;
    session = SessionController(
      authentication: auth,
      profiles: ProfileApi(
        baseUri: Uri.parse('http://localhost:8081'),
        client: MockClient(
          (_) async =>
              http.Response(jsonEncode({...profileJson, 'roles': roles}), 200),
        ),
      ),
    );
    api = ContestApi(
      baseUri: Uri.parse('http://localhost:8081'),
      client: MockClient((request) async {
        methods.add(request.method);
        if (status != 200) return http.Response('{}', status);
        if (request.method == 'POST') {
          expect(
            request.headers['Authorization'],
            'Bearer unit-test-access-token',
          );
          final body = jsonDecode(request.body) as Map<String, dynamic>;
          expect(body.length, 8);
          contests.add({...contestJson(), ...body});
          return http.Response(
            jsonEncode(contests.last),
            201,
            headers: {'content-type': 'application/json'},
          );
        }
        expect(request.headers.containsKey('Authorization'), isFalse);
        return http.Response(
          jsonEncode(
            request.url.path == '/api/v1/contests' ? contests : contests.single,
          ),
          200,
          headers: {'content-type': 'application/json'},
        );
      }),
    );
  });
  tearDown(() {
    session.dispose();
    api.close();
  });

  Future<void> list(WidgetTester tester) async {
    await session.initialize();
    await tester.pumpWidget(
      MaterialApp(
        home: ContestListPage(api: api, session: session),
      ),
    );
    await tester.pumpAndSettle();
  }

  testWidgets('anonymous users can read an empty list and cannot create', (
    tester,
  ) async {
    auth.authenticated = false;
    await list(tester);
    expect(find.text('Nu există concursuri încă.'), findsOneWidget);
    expect(find.text('Creează concurs'), findsNothing);
    expect(methods, ['GET']);
  });

  testWidgets(
    'participant has public list/details, without organizer controls',
    (tester) async {
      roles = ['participant'];
      contests.add(contestJson());
      await list(tester);
      expect(find.text('Creează concurs'), findsNothing);
      await tester.tap(find.text('Detalii'));
      await tester.pumpAndSettle();
      expect(find.text('Detalii concurs'), findsOneWidget);
      expect(find.text('Tema și regulamentul descriptiv.'), findsOneWidget);
      expect(find.textContaining('Nepermis'), findsOneWidget);
      expect(methods, ['GET', 'GET']);
    },
  );

  testWidgets('list HTTP failure is visible and retry recovers', (
    tester,
  ) async {
    status = 503;
    await list(tester);
    expect(find.textContaining('temporar indisponibil'), findsOneWidget);
    status = 200;
    await tester.tap(find.text('Reîncearcă lista'));
    await tester.pumpAndSettle();
    expect(find.text('Nu există concursuri încă.'), findsOneWidget);
  });

  testWidgets(
    'organizer validates form, selects required bool, creates and refreshes list',
    (tester) async {
      tester.view.physicalSize = const Size(1200, 1800);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      await list(tester);
      await tester.tap(find.text('Creează concurs'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Salvează concursul'));
      await tester.pumpAndSettle();
      expect(find.text('Completează titlul.'), findsOneWidget);
      expect(find.text('Alege explicit o opțiune.'), findsOneWidget);
      expect(methods, ['GET']);
      final fields = find.byType(TextFormField);
      final values = [
        'Lumină',
        'Tema și regulamentul descriptiv.',
        '2020-01-01 10:00',
        '2020-01-10 10:00',
        '2020-01-02 10:00',
        '2020-01-03 10:00',
        '2',
      ];
      for (var index = 0; index < values.length; index++) {
        await tester.enterText(fields.at(index), values[index]);
      }
      await tester.tap(find.byType(DropdownButtonFormField<bool>));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Nepermis').last);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Salvează concursul'));
      await tester.pumpAndSettle();
      expect(find.text('Concurs creat și salvat.'), findsOneWidget);
      expect(find.text('Lumină'), findsOneWidget);
      expect(methods, ['GET', 'POST', 'GET']);
      await tester.tap(find.text('Detalii'));
      await tester.pumpAndSettle();
      expect(find.text('Tema și regulamentul descriptiv.'), findsOneWidget);
      expect(methods.last, 'GET');
    },
  );

  testWidgets(
    'existing login/profile/logout remain available with contests enabled',
    (tester) async {
      auth.authenticated = false;
      await session.initialize();
      await tester.pumpWidget(SnapQuestApp(controller: session, contests: api));
      expect(find.text('Concursuri'), findsOneWidget);
      await tester.tap(find.text('Login'));
      await tester.pumpAndSettle();
      expect(find.text('unit-user'), findsOneWidget);
      expect(find.text('Creează concurs'), findsOneWidget);
      await tester.tap(find.text('Logout'));
      await tester.pumpAndSettle();
      expect(find.text('Login'), findsOneWidget);
      expect(find.text('Creează concurs'), findsNothing);
    },
  );
}
