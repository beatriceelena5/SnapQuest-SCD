class UserProfile {
  const UserProfile({
    required this.id,
    required this.keycloakSubject,
    required this.username,
    required this.email,
    required this.roles,
  });

  factory UserProfile.fromJson(Map<String, dynamic> json) => UserProfile(
    id: json['id'] as String,
    keycloakSubject: json['keycloakSubject'] as String,
    username: json['username'] as String?,
    email: json['email'] as String?,
    roles: List<String>.unmodifiable((json['roles'] as List).cast<String>()),
  );

  final String id;
  final String keycloakSubject;
  final String? username;
  final String? email;
  final List<String> roles;
}
