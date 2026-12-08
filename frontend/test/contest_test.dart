import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:snapquest/models/contest.dart';
import 'package:snapquest/services/contest_api.dart';

ContestDraft draft({
  String title = 'Light',
  int limit = 1,
  DateTime? registrationEnd,
  DateTime? judgingEnd,
}) => ContestDraft(
  title: title,
  description: 'The photography theme and descriptive rules.',
  registrationStartsAt: DateTime.parse('2020-01-01T10:00:00+02:00'),
  registrationEndsAt:
      registrationEnd ?? DateTime.parse('2020-01-10T10:00:00+02:00'),
  judgingStartsAt: DateTime.parse('2020-01-02T10:00:00+02:00'),
  judgingEndsAt: judgingEnd ?? DateTime.parse('2020-01-03T10:00:00+02:00'),
  publicVoteLimit: limit,
  allowParticipantVoting: false,
);

Map<String, Object> contestJson() => {
  ...draft().toJson(),
  'id': 'e77a6475-3ab3-4f66-9c52-6cb2f881ba12',
  'organizerId': 'f9dcf242-f898-4a57-8508-a3a1db15ac50',
};

void main() {
  test('historical, overlapping intervals are allowed; JSON has eight fields and UTC dates', () {
    final value = draft();
    expect(value.validationError, isNull);
    expect(value.toJson().length, 8);
    expect(value.toJson().containsKey('organizerId'), isFalse);
    expect(value.toJson()['allowParticipantVoting'], false);
    expect(value.toJson()['registrationStartsAt'], '2020-01-01T08:00:00.000Z');
  });

  test('only each interval must be strictly increasing', () {
    expect(
      draft(registrationEnd: DateTime.utc(2020, 1, 1, 8)).validationError,
      isNotNull,
    );
    expect(
      draft(judgingEnd: DateTime.utc(2020, 1, 1)).validationError,
      isNotNull,
    );
    expect(draft().validationError, isNull);
  });

  test('blank text, upper text bounds and vote minimum are validated', () {
    expect(draft(title: ' \n ').validationError, isNotNull);
    expect(draft(title: 'a' * 201).validationError, isNotNull);
    expect(draft(title: 'a' * 200).validationError, isNull);
    expect(draft(limit: 0).validationError, isNotNull);
  });

  test('local date construction rejects invalid calendar normalization', () {
    expect(localContestDateTime(2026, 2, 29, 12, 0), isNull);
    expect(localContestDateTime(2026, 12, 1, 24, 0), isNull);
    expect(localContestDateTime(2026, 13, 1, 10, 0), isNull);
    final local = localContestDateTime(2020, 2, 29, 12, 34)!;
    expect(local.isUtc, isFalse);
    expect(formatLocalContestDate(local), '29 Feb 2020, 12:34');
    expect(
      DateTime.parse(draft().toJson()['registrationStartsAt']! as String).isUtc,
      isTrue,
    );
  });

  test('public list and detail use GET without a bearer token', () async {
    final paths = <String>[];
    final api = ContestApi(
      baseUri: Uri.parse('http://localhost:8081'),
      client: MockClient((request) async {
        expect(request.method, 'GET');
        expect(request.headers.containsKey('Authorization'), isFalse);
        paths.add(request.url.path);
        return http.Response(
          jsonEncode(paths.length == 1 ? [contestJson()] : contestJson()),
          200,
          headers: {'content-type': 'application/json'},
        );
      }),
    );
    addTearDown(api.close);
    final list = await api.list();
    expect(
      (await api.get(list.single.id)).organizerId,
      contestJson()['organizerId'],
    );
    expect(paths, ['/api/v1/contests', '/api/v1/contests/${list.single.id}']);
  });

  test(
    'POST sends the access token and eight fields and accepts 201',
    () async {
      final api = ContestApi(
        baseUri: Uri.parse('http://localhost:8081'),
        client: MockClient((request) async {
          expect(request.method, 'POST');
          expect(
            request.headers['Authorization'],
            'Bearer unit-test-access-token',
          );
          expect(jsonDecode(request.body), draft().toJson());
          return http.Response(
            jsonEncode(contestJson()),
            201,
            headers: {'content-type': 'application/json'},
          );
        }),
      );
      addTearDown(api.close);
      expect(
        (await api.create(
          draft(),
          'unit-test-access-token',
        )).data.allowParticipantVoting,
        isFalse,
      );
    },
  );

  for (final status in [400, 401, 403, 404, 409, 503, 500]) {
    test('HTTP $status has a safe, specific message', () async {
      final api = ContestApi(
        baseUri: Uri.parse('http://localhost:8081'),
        client: MockClient(
          (_) async => http.Response('private response body', status),
        ),
      );
      addTearDown(api.close);
      await expectLater(
        api.get('missing'),
        throwsA(
          isA<ContestApiException>()
              .having((error) => error.statusCode, 'status', status)
              .having(
                (error) => error.message,
                'message',
                isNot(contains('private response body')),
              ),
        ),
      );
    });
  }

  test('400 ProblemResponse detail is displayed and malformed success JSON is sanitized', () async {
    var status = 400;
    final api = ContestApi(
      baseUri: Uri.parse('http://localhost:8081'),
      client: MockClient(
        (_) async => status == 400
            ? http.Response(
                jsonEncode({
                  'status': 400,
                  'detail': 'Check the registration period.',
                }),
                status,
                headers: {
                  'content-type': 'application/problem+json; charset=utf-8',
                },
              )
            : http.Response('private invalid JSON', 200),
      ),
    );
    addTearDown(api.close);
    await expectLater(
      api.get('id'),
      throwsA(
        isA<ContestApiException>().having(
          (e) => e.message,
          'detail',
          'Check the registration period.',
        ),
      ),
    );
    status = 200;
    await expectLater(
      api.list(),
      throwsA(
        isA<ContestApiException>().having((e) => e.statusCode, 'status', 500),
      ),
    );
  });
}
