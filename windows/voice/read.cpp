// The CPU recognizer and Windows OCR share the existing signed DLL boundary.
// Call on a fresh MTA worker. The caller supplies a masked, in-memory JPEG.
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Foundation.Collections.h>
#include <winrt/Windows.Globalization.h>
#include <winrt/Windows.Graphics.Imaging.h>
#include <winrt/Windows.Media.Ocr.h>
#include <winrt/Windows.Security.Cryptography.h>
#include <winrt/Windows.Storage.Streams.h>
#include <algorithm>
#include <string>

extern "C" __declspec(dllexport) int sky_read(const wchar_t* jpeg,wchar_t* dest,int length) noexcept {
    if (!jpeg || !dest || length < 2) return -1;
    using namespace winrt;
    using namespace Windows::Graphics::Imaging;
    using namespace Windows::Storage::Streams;
    try {
        init_apartment(apartment_type::multi_threaded);
        struct Cleanup { ~Cleanup() { winrt::uninit_apartment(); } } cleanup;
        auto engine = Windows::Media::Ocr::OcrEngine::TryCreateFromUserProfileLanguages();
        if (!engine) return -2;
        auto data = Windows::Security::Cryptography::CryptographicBuffer::DecodeFromBase64String(hstring(jpeg));
        InMemoryRandomAccessStream stream;
        stream.WriteAsync(data).get();
        stream.Seek(0);
        auto decoder = BitmapDecoder::CreateAsync(stream).get();
        auto bitmap = decoder.GetSoftwareBitmapAsync(BitmapPixelFormat::Bgra8, BitmapAlphaMode::Ignore).get();
        auto result = engine.RecognizeAsync(bitmap).get();
        std::wstring text;
        for (auto line : result.Lines()) {
            if (!text.empty()) text += L"\n";
            text += line.Text().c_str();
            if (text.size() >= size_t(length-1)) break;
        }
        const auto count = (std::min)(text.size(),size_t(length-1));
        text.copy(dest,count);
        dest[count]=0;
        return int(count);
    } catch (...) { return -1; }
}
