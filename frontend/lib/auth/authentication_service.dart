abstract interface class AuthenticationService {
  bool get isAuthenticated;
  Future<void> initialize();
  Future<void> login();
  Future<void> logout();
  Future<String?> accessToken();
  Future<void> dispose();
}
