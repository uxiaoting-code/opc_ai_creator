import '../../core/network/api_client.dart';

class CreatorAgentSkillRepository {
  CreatorAgentSkillRepository(this._api);
  final ApiClient _api;

  Future<List<Map<String, dynamic>>> list() async {
    final data = await _api.get<List<dynamic>>(
      '/ai/skills',
      parser: (value) => List<dynamic>.from(value as List),
    );
    return (data ?? const [])
        .map((item) => Map<String, dynamic>.from(item as Map))
        .toList();
  }

  Future<Map<String, dynamic>> run({
    required String code,
    required String message,
    int? orderId,
    int? providerConfigId,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      '/ai/skills/$code/run',
      body: {
        'message': message,
        'orderId': ?orderId,
        'providerConfigId': ?providerConfigId,
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    return data!;
  }

  Future<Map<String, dynamic>> confirm({
    required String runNo,
    required int styleId,
    required int providerConfigId,
    required String prompt,
    String? negativePrompt,
    Map<String, dynamic>? params,
  }) async {
    final data = await _api.post<Map<String, dynamic>>(
      '/ai/skills/runs/$runNo/confirm',
      body: {
        'styleId': styleId,
        'providerConfigId': providerConfigId,
        'prompt': prompt,
        'negativePrompt': negativePrompt,
        'params': params ?? const {},
      },
      parser: (value) => Map<String, dynamic>.from(value as Map),
    );
    return data!;
  }
}
