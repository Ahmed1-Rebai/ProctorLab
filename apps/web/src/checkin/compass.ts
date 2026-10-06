import { useEffect, useState } from 'react'

type OrientationEventWithCompass = DeviceOrientationEvent & { webkitCompassHeading?: number }

type PermissionRequest = { requestPermission?: () => Promise<'granted' | 'denied'> }

/** iOS asks before giving the compass; the request must come from a tap. */
export function compassNeedsPermission() {
  return typeof DeviceOrientationEvent !== 'undefined' && typeof (DeviceOrientationEvent as unknown as PermissionRequest).requestPermission === 'function'
}

export async function askForCompass() {
  try {
    return (await (DeviceOrientationEvent as unknown as PermissionRequest).requestPermission!()) === 'granted'
  } catch {
    return false
  }
}

/**
 * Where the phone's back camera points, in degrees clockwise from north, when the phone has a compass (undefined
 * otherwise). Android gives it as an absolute orientation, iOS as webkitCompassHeading.
 */
export function useHeading(enabled: boolean) {
  const [heading, setHeading] = useState<number>()
  useEffect(() => {
    if (!enabled || typeof window === 'undefined' || !('DeviceOrientationEvent' in window)) return
    const onOrientation = (e: Event) => {
      const event = e as OrientationEventWithCompass
      if (typeof event.webkitCompassHeading === 'number') setHeading(event.webkitCompassHeading)
      else if (event.absolute && event.alpha !== null) setHeading((360 - event.alpha) % 360)
    }
    const absolute = 'ondeviceorientationabsolute' in window
    const name = absolute ? 'deviceorientationabsolute' : 'deviceorientation'
    window.addEventListener(name, onOrientation)
    return () => window.removeEventListener(name, onOrientation)
  }, [enabled])
  return heading
}

/** The signed turn from one heading to another, -180…180 (positive: to the right). */
export function turnBetween(from: number, to: number) {
  return ((to - from + 540) % 360) - 180
}
