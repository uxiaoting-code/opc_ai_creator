import '../../core/network/api_client.dart';
import '../../core/config/app_config.dart';
import '../models/creator_access_token.dart';

class CreatorAccessTokenRepository {
  CreatorAccessTokenRepository(this._api);
  final ApiClient _api;

  Future<List<CreatorAccessToken>> list() async {
    final data = await _api.get<List<dynamic>>(
      ApiEndpoints.accessTokens,
      parser: (value) => List<dynamic>.from(value as List),
    );
    return (data ?? const [])
        .map((item) => CreatorAccessToken.fromJson(
              Map<String, dynamic>.from(item as Map),
            ))
        .toList();
  }

  Future<CreatorAccessTokenCreated> create({
    required String name,
    int expiresInDays = 90,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      ApiEndpoints.accessTokens,
      body: {
        'name': name,
        'expiresInDays': expiresInDays,
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    return CreatorAccessTokenCreated.fromJson(data!);
  }

  Future<void> revoke(int id) async {
    await _api.delete<void>(ApiEndpoints.accessToken(id));
  }
}
