class CreatorAccessToken {
  const CreatorAccessToken({
    required this.id,
    required this.name,
    required this.tokenPrefix,
    required this.scopes,
    required this.expiresAt,
    required this.active,
    this.lastUsedAt,
    this.revokedAt,
  });

  final int id;
  final String name;
  final String tokenPrefix;
  final List<String> scopes;
  final String expiresAt;
  final String? lastUsedAt;
  final String? revokedAt;
  final bool active;

  factory CreatorAccessToken.fromJson(Map<String, dynamic> json) {
    return CreatorAccessToken(
      id: (json['id'] as num).toInt(),
      name: json['name'] as String? ?? '',
      tokenPrefix: json['tokenPrefix'] as String? ?? '',
      scopes: (json['scopes'] as List? ?? const [])
          .map((item) => item.toString())
          .toList(),
      expiresAt: json['expiresAt'] as String? ?? '',
      lastUsedAt: json['lastUsedAt'] as String?,
      revokedAt: json['revokedAt'] as String?,
      active: json['active'] == true,
    );
  }
}

class CreatorAccessTokenCreated {
  const CreatorAccessTokenCreated({
    required this.id,
    required this.name,
    required this.token,
    required this.expiresAt,
  });

  final int id;
  final String name;
  final String token;
  final String expiresAt;

  factory CreatorAccessTokenCreated.fromJson(Map<String, dynamic> json) {
    return CreatorAccessTokenCreated(
      id: (json['id'] as num).toInt(),
      name: json['name'] as String? ?? '',
      token: json['token'] as String? ?? '',
      expiresAt: json['expiresAt'] as String? ?? '',
    );
  }
}
