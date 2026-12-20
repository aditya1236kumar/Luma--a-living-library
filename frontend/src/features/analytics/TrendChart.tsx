import { useEffect, useRef } from 'react'
import { Chart, BarController, BarElement, CategoryScale, LinearScale, Tooltip } from 'chart.js'
import { useReader } from '../reader/ReaderProvider'

Chart.register(BarController, BarElement, CategoryScale, LinearScale, Tooltip)

export default function TrendChart({
  labels,
  values,
  unit,
}: {
  labels: string[]
  values: number[]
  unit: string
}) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const theme = useReader().reader.theme
  useEffect(() => {
    const el = canvas.current!
    const colors = getComputedStyle(el)
    const color = (token: string) => colors.getPropertyValue(token).trim()
    const chart = new Chart(el, {
      type: 'bar',
      data: {
        labels,
        datasets: [
          {
            label: unit,
            data: values,
            backgroundColor: color('--pine'),
            hoverBackgroundColor: color('--outline'),
            borderRadius: 5,
            maxBarThickness: 36,
          },
        ],
      },
      options: {
        maintainAspectRatio: false,
        animation: false,
        scales: {
          x: { ticks: { color: color('--muted'), maxRotation: 0 }, grid: { display: false } },
          y: {
            beginAtZero: true,
            ticks: { color: color('--muted'), precision: 0, maxTicksLimit: 5 },
            grid: { color: color('--line') },
          },
        },
      },
    })
    return () => chart.destroy()
  }, [labels, values, unit, theme])
  return (
    <div className="trend-canvas" aria-hidden="true">
      <canvas ref={canvas} />
    </div>
  )
}
