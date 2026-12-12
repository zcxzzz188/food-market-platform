export function pageQuery({ pageNum = 1, pageSize = 20, ...filters } = {}) {
  const query = new URLSearchParams({ pageNum, pageSize })
  for (const [key, value] of Object.entries(filters)) {
    if (value !== '' && value !== null && value !== undefined) query.set(key, String(value))
  }
  return query.toString()
}
