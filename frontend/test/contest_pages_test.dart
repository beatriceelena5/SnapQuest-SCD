import 'dart:async';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:material_ui/material_ui.dart';
import 'package:snapquest/app.dart';
import 'package:snapquest/auth/session_controller.dart';
import 'package:snapquest/services/contest_api.dart';
import 'package:snapquest/services/profile_api.dart';
import 'package:snapquest/theme/app_theme.dart';

import 'contest_test.dart' show contestJson;
import 'helpers/fake_authentication.dart';

void main() {
  late SessionController session;
  late FakeAuthentication auth;
  late ContestApi api;
  late List<Map<String, Object>> contests;
  late List<String> methods;
  List<String> roles = ['organizer'];
  int status = 200;
  Completer<void>? pendingList;

  setUp(() {
    auth = FakeAuthentication(authenticated: true);
    roles = ['organizer'];
    contests = [];
    methods = [];
    status = 200;
    pendingList = null;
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
          expect(body['allowParticipantVoting'], isFalse);
          expect(
            (body['registrationStartsAt'] as String).endsWith('Z'),
            isTrue,
          );
          contests.add({...contestJson(), ...body});
          return http.Response(
            jsonEncode(contests.last),
            201,
            headers: {'content-type': 'application/json'},
          );
        }
        expect(request.headers.containsKey('Authorization'), isFalse);
        if (request.url.path == '/api/v1/contests') {
          await pendingList?.future;
          return http.Response(
            jsonEncode(contests),
            200,
            headers: {'content-type': 'application/json'},
          );
        }
        final contest = contests.firstWhere(
          (value) => request.url.path.endsWith(value['id']! as String),
        );
        return http.Response(
          jsonEncode(contest),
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

  Future<void> start(
    WidgetTester tester, {
    double width = 1200,
    double height = 1000,
  }) async {
    tester.view.physicalSize = Size(width, height);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await session.initialize();
    await tester.pumpWidget(SnapQuestApp(controller: session, contests: api));
    await tester.pumpAndSettle();
  }

  Future<void> openList(WidgetTester tester) async {
    await start(tester);
    await tester.tap(find.text('Contests'));
    await tester.pumpAndSettle();
  }

  Future<void> selectDate(WidgetTester tester, int index, String day) async {
    final field = find.byKey(Key('contest-date-$index'));
    expect(
      tester
          .widget<TextField>(
            find.descendant(of: field, matching: find.byType(TextField)),
          )
          .readOnly,
      isTrue,
    );
    await tester.ensureVisible(field);
    await tester.tap(field);
    await tester.pumpAndSettle();
    expect(find.byType(DatePickerDialog), findsOneWidget);
    await tester.tap(
      find.descendant(
        of: find.byType(DatePickerDialog),
        matching: find.byIcon(Icons.arrow_drop_down),
      ),
    );
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('2020'),
      -200,
      scrollable: find.descendant(
        of: find.byType(YearPicker),
        matching: find.byType(Scrollable),
      ),
    );
    await tester.tap(find.text('2020'));
    await tester.pumpAndSettle();
    await tester.tap(find.text(day).last);
    await tester.tap(find.text('Next'));
    await tester.pumpAndSettle();
    expect(find.byType(TimePickerDialog), findsOneWidget);
    await tester.tap(find.byIcon(Icons.keyboard_outlined));
    await tester.pumpAndSettle();
    final timeFields = find.descendant(
      of: find.byType(TimePickerDialog),
      matching: find.byType(TextFormField),
    );
    await tester.enterText(timeFields.at(0), '10');
    await tester.enterText(timeFields.at(1), '00');
    await tester.tap(find.text('Set Time'));
    await tester.pumpAndSettle();
    expect(
      tester.widget<TextFormField>(field).controller!.text,
      endsWith('2020, 10:00'),
    );
  }

  testWidgets('anonymous users can read an empty list and cannot create', (
    tester,
  ) async {
    auth.authenticated = false;
    await openList(tester);
    expect(find.text('No contests found'), findsOneWidget);
    expect(find.text('Create Contest'), findsNothing);
    expect(methods, ['GET']);
    expect(find.byType(AppBar), findsOneWidget);
  });

  testWidgets(
    'participant has public list/details, without organizer controls',
    (tester) async {
      final semantics = tester.ensureSemantics();
      try {
        roles = ['participant'];
        contests.add(contestJson());
        await openList(tester);
        expect(find.text('Create Contest'), findsNothing);
        await tester.tap(find.text('View Details'));
        await tester.pumpAndSettle();
        expect(find.text('Contest Details'), findsOneWidget);
        expect(
          find.text('The photography theme and descriptive rules.'),
          findsOneWidget,
        );
        expect(
          find.bySemanticsLabel('The photography theme and descriptive rules.'),
          findsOneWidget,
        );
        expect(find.text('Not Allowed'), findsOneWidget);
        expect(methods, ['GET', 'GET']);
        expect(find.byType(AppBar), findsOneWidget);
        await tester.tap(find.text('Back to Contests'));
        await tester.pumpAndSettle();
        expect(find.text('Light'), findsOneWidget);
      } finally {
        semantics.dispose();
      }
    },
  );

  testWidgets('list HTTP failure is visible and retry recovers', (
    tester,
  ) async {
    status = 503;
    await openList(tester);
    expect(find.textContaining('temporarily unavailable'), findsOneWidget);
    status = 200;
    await tester.tap(find.text('Try Again'));
    await tester.pumpAndSettle();
    expect(find.text('No contests found'), findsOneWidget);
  });

  testWidgets(
    'organizer validates form, selects dates and required bool, creates and refreshes list',
    (tester) async {
      await start(tester, height: 1900);
      await tester.tap(find.text('Contests'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Create Contest'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Save Contest'));
      await tester.tap(find.text('Save Contest'));
      await tester.pumpAndSettle();
      expect(find.text('Enter a title.'), findsOneWidget);
      expect(find.text('Select a date and time.'), findsNWidgets(4));
      expect(find.text('Choose an option.'), findsOneWidget);
      expect(methods, ['GET']);
      final fields = find.byType(TextFormField);
      await tester.enterText(fields.at(0), 'Light');
      await tester.enterText(
        fields.at(1),
        'The photography theme and descriptive rules.',
      );
      await selectDate(tester, 0, '1');
      await selectDate(tester, 1, '1');
      await selectDate(tester, 2, '1');
      await selectDate(tester, 3, '2');
      await tester.ensureVisible(fields.last);
      await tester.enterText(fields.last, '2');
      await tester.tap(find.byType(DropdownButtonFormField<bool>));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Not Allowed').last);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save Contest'));
      await tester.pumpAndSettle();
      expect(
        find.text('Registration End must be after Registration Start.'),
        findsOneWidget,
      );
      expect(methods, ['GET']);
      await selectDate(tester, 1, '2');
      status = 503;
      await tester.ensureVisible(find.text('Save Contest'));
      await tester.tap(find.text('Save Contest'));
      await tester.pumpAndSettle();
      expect(
        find.text('The contest service is temporarily unavailable.'),
        findsOneWidget,
      );
      expect(contests, isEmpty);
      status = 200;
      await tester.tap(find.text('Save Contest'));
      await tester.pumpAndSettle();
      expect(find.text('Contest created successfully'), findsOneWidget);
      expect(find.text('Light'), findsOneWidget);
      expect(methods, ['GET', 'POST', 'POST', 'GET']);
      await tester.tap(find.text('View Details'));
      await tester.pumpAndSettle();
      expect(
        find.text('The photography theme and descriptive rules.'),
        findsOneWidget,
      );
      expect(methods.last, 'GET');
    },
  );

  testWidgets(
    'existing login/profile/logout remain available with contests enabled',
    (tester) async {
      auth.authenticated = false;
      await start(tester);
      expect(find.text('Contests'), findsOneWidget);
      await tester.tap(find.byKey(const Key('login-button')));
      await tester.pumpAndSettle();
      expect(find.text('unit-user'), findsOneWidget);
      expect(find.text('Create Contest'), findsOneWidget);
      await tester.tap(find.text('Contests'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('My Profile'));
      await tester.pumpAndSettle();
      expect(find.text('unit@example.invalid'), findsOneWidget);
      await tester.tap(find.text('Logout'));
      await tester.pumpAndSettle();
      expect(find.text('Login'), findsNWidgets(2));
      expect(find.text('Create Contest'), findsNothing);
    },
  );

  testWidgets(
    'public search is case insensitive, survives navigation and clears without changing data',
    (tester) async {
      auth.authenticated = false;
      contests.addAll([
        contestJson(),
        {...contestJson(), 'id': 'second', 'title': 'City Stories'},
      ]);
      await start(tester);
      final search = find.byKey(const Key('contest-search'));
      await tester.enterText(search, 'lIgHt');
      await tester.pumpAndSettle();
      expect(find.text('Light'), findsOneWidget);
      expect(find.text('City Stories'), findsNothing);
      await tester.tap(find.text('View Details'));
      await tester.pumpAndSettle();
      expect(find.byType(AppBar), findsOneWidget);
      expect(tester.widget<TextField>(search).controller!.text, 'lIgHt');
      await tester.enterText(search, 'missing');
      await tester.pumpAndSettle();
      expect(find.text('No contests found'), findsOneWidget);
      expect(find.text('Contest Details'), findsNothing);
      await tester.tap(find.byTooltip('Clear Search'));
      await tester.pumpAndSettle();
      expect(find.text('Light'), findsOneWidget);
      expect(find.text('City Stories'), findsOneWidget);
      expect(contests.length, 2);
      expect(methods.where((method) => method != 'GET'), isEmpty);
    },
  );

  testWidgets(
    'compact header keeps search visible while navigating and scrolling the form',
    (tester) async {
      await start(tester, width: 390, height: 844);
      expect(find.text('Search contests...'), findsOneWidget);
      await tester.tap(find.byTooltip('Navigation'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Create Contest'));
      await tester.pumpAndSettle();
      final position = tester.getTopLeft(find.byType(AppBar));
      await tester.ensureVisible(find.text('Save Contest'));
      await tester.pumpAndSettle();
      expect(tester.getTopLeft(find.byType(AppBar)), position);
      expect(
        find.byKey(const Key('contest-search')).hitTestable(),
        findsOneWidget,
      );
      expect(tester.takeException(), isNull);
      await tester.enterText(
        find.byKey(const Key('contest-search')),
        'not found',
      );
      await tester.pumpAndSettle();
      expect(find.text('No contests found'), findsOneWidget);
      expect(tester.takeException(), isNull);
      tester.view.physicalSize = const Size(320, 844);
      await tester.pumpAndSettle();
      expect(
        find.byKey(const Key('contest-search')).hitTestable(),
        findsOneWidget,
      );
      expect(find.byTooltip('Navigation').hitTestable(), findsOneWidget);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'loading and picker cancellation preserve state and the theme is shared',
    (tester) async {
      await start(tester);
      final context = tester.element(find.byType(AppBar));
      expect(Theme.of(context).colorScheme.primary, AppTheme.crimsonViolet);
      expect(Theme.of(context).scaffoldBackgroundColor, AppTheme.lavenderBlush);
      expect(Theme.of(context).textTheme.bodyMedium!.fontFamily, 'Montserrat');
      pendingList = Completer<void>();
      await tester.tap(find.text('Contests'));
      await tester.pump();
      expect(find.text('Loading contests…'), findsOneWidget);
      pendingList!.complete();
      await tester.pumpAndSettle();
      await tester.tap(find.text('Create Contest'));
      await tester.pumpAndSettle();
      final date = find.byKey(const Key('contest-date-0'));
      await tester.ensureVisible(date);
      await tester.tap(find.byTooltip('Select Registration Start'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Cancel').last);
      await tester.pumpAndSettle();
      expect(tester.widget<TextFormField>(date).controller!.text, isEmpty);
      await tester.tap(date);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Next'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Cancel').last);
      await tester.pumpAndSettle();
      expect(tester.widget<TextFormField>(date).controller!.text, isEmpty);
      expect(methods, ['GET']);
    },
  );
}
