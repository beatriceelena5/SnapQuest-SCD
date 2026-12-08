class AppConfig {
  const AppConfig({
    required this.issuer,
    required this.contestApi,
    required this.appUri,
  });

  factory AppConfig.fromEnvironment() => AppConfig(
    issuer: Uri.parse(
      const String.fromEnvironment(
        'KEYCLOAK_ISSUER',
        defaultValue: 'http://localhost:8080/realms/snapquest',
      ),
    ),
    contestApi: Uri.parse(
      const String.fromEnvironment(
        'CONTEST_API_URL',
        defaultValue: 'http://localhost:8081',
      ),
    ),
    appUri: Uri.base.resolve('/'),
  );

  static const clientId = 'snapquest-web';
  final Uri issuer;
  final Uri contestApi;
  final Uri appUri;
  Uri get callbackUri => appUri.resolve('auth/callback.html');
}
