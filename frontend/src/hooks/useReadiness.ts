import { useQuery } from '@tanstack/react-query'
import { fetchReadiness } from '../services/health'

export function useReadiness() {
  return useQuery({
    queryKey: ['readiness'],
    queryFn: ({ signal }) => fetchReadiness(signal),
    retry: false,
    refetchInterval: 30000,
  })
}
