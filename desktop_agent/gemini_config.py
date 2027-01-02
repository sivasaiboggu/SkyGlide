"""Windows preview policy. Project quotas vary. These are estimates, not grants."""
LIVE = "gemini-4-live"
FLASH = "gemini-3.5-flash-lite"
BACKUP = "gemini-3.1-flash-lite"
MANUAL = "gemini-helium"
TRANSCRIBE = "gemini-transcribe-live-1"
DAILY_ESTIMATE = {TRANSCRIBE: None, LIVE: None, FLASH: 400, BACKUP: None, MANUAL: 20}
THINKING = "MINIMAL"
SPACING = 4.0
MAX_RETRY_WAIT = 15
MAX_PACKETS = 45 * 25  # One consented screen turn, mono 16 kHz, 40 ms per packet
HOST = "generativelanguage.googleapis.com"
LIVE_URL = f"wss://{HOST}/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

# Session safety limits. The estimates above never authorize an upload.
MAX_FRAMES = 45
MAX_EDGE = 1280
MAX_COMMAND = 500
MAX_RESPONSE = 131072
