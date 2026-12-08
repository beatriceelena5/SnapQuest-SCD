import 'package:snapquest/auth/authentication_service.dart';

class FakeAuthentication implements AuthenticationService {
  FakeAuthentication({this.authenticated = false});

  bool authenticated;
  String? token = 'unit-test-access-token';
  Object? initializationError;
  int logins = 0;
  int logouts = 0;

  @override
  bool get isAuthenticated => authenticated;

  @override
  Future<void> initialize() async {
    if (initializationError case final error?) throw error;
  }

  @override
  Future<void> login() async {
    logins++;
    authenticated = true;
  }

  @override
  Future<void> logout() async {
    logouts++;
    authenticated = false;
  }

  @override
  Future<String?> accessToken() async => token;

  @override
  Future<void> dispose() async {
    authenticated = false;
  }
}

const profileJson = {
  'id': 'f9dcf242-f898-4a57-8508-a3a1db15ac50',
  'keycloakSubject': 'test-subject',
  'username': 'unit-user',
  'email': 'unit@example.invalid',
  'roles': ['participant'],
};
