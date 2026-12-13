import { useEffect, useState } from "react";

const DAY_START_HOUR = 6;
const DAY_END_HOUR = 19;
const REFRESH_MS = 60 * 1000;

function isDaylightNow() {
  const now = new Date();
  const hour = now.getHours() + now.getMinutes() / 60;
  return hour >= DAY_START_HOUR && hour < DAY_END_HOUR;
}

export function useRoomDaylight(): boolean {
  const [daylight, setDaylight] = useState(isDaylightNow);

  useEffect(() => {
    const update = () => setDaylight(isDaylightNow());
    update();
    const timer = window.setInterval(update, REFRESH_MS);
    return () => window.clearInterval(timer);
  }, []);

  return daylight;
}
