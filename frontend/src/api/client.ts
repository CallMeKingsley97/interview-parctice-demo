import { ApiError, type ApiErrorBody } from "./types";

export async function api<T>(path: string, options: { method?: string; body?: BodyInit | object } = {}): Promise<T> {
  const method = options.method ?? "GET";
  const headers = new Headers();
  let body: BodyInit | undefined;
  if (options.body instanceof FormData || typeof options.body === "string" || options.body instanceof Blob) {
    body = options.body;
  } else if (options.body != null) {
    headers.set("Content-Type", "application/json");
    body = JSON.stringify(options.body);
  }

  let response: Response;
  try {
    response = await fetch(path, { method, headers, body });
  } catch {
    throw new ApiError("The interview service did not respond.");
  }

  const data = (await response.json().catch(() => ({}))) as T & ApiErrorBody;
  if (!response.ok) {
    throw new ApiError(data.error?.message || "The interview service rejected the request.", data.error?.code || "", response.status);
  }
  return data;
}

export function withTicket(url: string, ticket: string): string {
  const next = new URL(url, location.href);
  next.searchParams.set("ticket", ticket);
  return next.toString();
}
