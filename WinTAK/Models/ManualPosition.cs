using System;
using System.Globalization;

namespace ICUVideoStreamer.Models
{
    /// <summary>A position typed by the user. Refused with a reason when it isn't one: it goes to
    /// every map on the TAK server, so a typing mistake must never be sent.</summary>
    public sealed class ManualPosition
    {
        public double Latitude  { get; private set; }
        public double Longitude { get; private set; }
        public double Altitude  { get; private set; }

        /// <summary>Null when the text is a position. An empty altitude keeps
        /// <paramref name="currentAltitude"/>.</summary>
        public static string Parse(string lat, string lon, string alt, double currentAltitude,
                                   CultureInfo culture, out ManualPosition position)
        {
            position = null;
            if (!TryNumber(lat, out double la) || !(la >= -90 && la <= 90)) // written so that NaN fails too
                return "Latitude must be a number from -90 to 90. The location was not changed.";
            if (!TryNumber(lon, out double lo) || !(lo >= -180 && lo <= 180))
                return "Longitude must be a number from -180 to 180. The location was not changed.";

            double al = currentAltitude;
            if (!string.IsNullOrWhiteSpace(alt)
                && (IsAmbiguous(alt, culture) || !TryNumber(alt, out al) || !(al >= -900 && al <= 19000)))
                return "Altitude must be a number of metres from -900 to 19000, without thousands separators. "
                     + "The location was not changed.";

            position = new ManualPosition { Latitude = la, Longitude = lo, Altitude = al };
            return null;
        }

        // Point and comma both mean the decimal separator, whatever Windows is set to. double.Parse
        // in German reads the point as a thousands separator and turned 41.25 into 4125.
        private static bool TryNumber(string text, out double value) =>
            double.TryParse((text ?? "").Trim().Replace(',', '.'),
                NumberStyles.AllowLeadingSign | NumberStyles.AllowDecimalPoint,
                CultureInfo.InvariantCulture, out value);

        // "1,234" is 1234 to one user and 1.234 to another. The range check catches that for
        // latitude and longitude, but both are possible altitudes.
        private static bool IsAmbiguous(string text, CultureInfo culture)
        {
            string t = text.Trim();
            int i = t.LastIndexOfAny(new[] { '.', ',' });
            return i >= 0 && t.Length - i - 1 == 3
                && t[i].ToString() != culture.NumberFormat.NumberDecimalSeparator;
        }
    }
}
