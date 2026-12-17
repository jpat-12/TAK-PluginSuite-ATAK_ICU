using System;
using System.Collections.Generic;
using System.Text.RegularExpressions;

namespace ICUVideoStreamer.Services
{
    /// <summary>
    /// Removes credentials from stream URLs before they are shared (CoT, clipboard) or
    /// written anywhere (status line, temp files). Mirrors the ATAK plugin's UrlRedactor.
    /// </summary>
    public static class UrlRedactor
    {
        // Query parameters that carry a secret (MediaMTX ?user=&pass=, SRT passphrase, …).
        private static readonly HashSet<string> SecretParams = new HashSet<string>(
            new[] { "user", "username", "pass", "password", "passwd", "pwd",
                    "passphrase", "token", "key", "auth", "secret" },
            StringComparer.OrdinalIgnoreCase);

        // scheme://userinfo@ — greedy, so a raw '@' inside a password is covered too.
        private static readonly Regex UserInfo =
            new Regex(@"([A-Za-z][A-Za-z0-9+.-]*://)([^/?#\s""'<>]*)@", RegexOptions.Compiled);

        private static readonly Regex SecretQuery = new Regex(
            @"([?&](?:user|username|pass|password|passwd|pwd|passphrase|token|key|auth|secret)=)([^&#\s""'<>]*)",
            RegexOptions.Compiled | RegexOptions.IgnoreCase);

        // MediaMTX SRT stream ids may carry credentials: action:path:user:pass.
        private static readonly Regex StreamIdCreds = new Regex(
            @"((?i:streamid)=(?:publish|read):[^:&#\s""'<>]*):[^&#\s""'<>]*", RegexOptions.Compiled);

        /// <summary>The URL with no userinfo and no secret query parameters.</summary>
        public static string StripCredentials(string url)
        {
            if (string.IsNullOrEmpty(url)) return url;
            string output = url;

            var m = UserInfo.Match(output);
            if (m.Success)
                output = output.Substring(0, m.Groups[2].Index) + output.Substring(m.Index + m.Length);

            int q = output.IndexOf('?');
            if (q >= 0)
            {
                int hash = output.IndexOf('#', q);
                string head  = output.Substring(0, q);
                string query = hash >= 0 ? output.Substring(q + 1, hash - q - 1) : output.Substring(q + 1);
                string frag  = hash >= 0 ? output.Substring(hash) : "";
                var kept = new List<string>();
                foreach (string pair in query.Split('&'))
                {
                    if (pair.Length == 0) continue;
                    int eq = pair.IndexOf('=');
                    string name = eq >= 0 ? pair.Substring(0, eq) : pair;
                    if (SecretParams.Contains(name)) continue;
                    kept.Add(string.Equals(name, "streamid", StringComparison.OrdinalIgnoreCase)
                        ? StreamIdCreds.Replace(pair, "$1") : pair);
                }
                output = kept.Count > 0 ? head + "?" + string.Join("&", kept) + frag : head + frag;
            }
            return output;
        }

        /// <summary>Masks credentials anywhere in free text (log/status lines).</summary>
        public static string Redact(string text)
        {
            if (string.IsNullOrEmpty(text)) return text;
            string output = UserInfo.Replace(text, "$1***@");
            output = SecretQuery.Replace(output, "$1***");
            output = StreamIdCreds.Replace(output, "$1:***");
            return output;
        }
    }
}
