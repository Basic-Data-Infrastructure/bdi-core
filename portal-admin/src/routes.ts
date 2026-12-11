import type { Component } from 'vue'
import type { RouteRecordRaw } from 'vue-router'

export type Layout = 'admin'

declare module 'vue-router' {
  interface RouteMeta {
    layout?: Layout
    /** The terminal cards render bare — no shell chrome at all. */
    bare?: boolean
  }
}

export interface AdminPortalScreens {
  dashboard: Component
  requests: Component
  requestDetails: Component
  newRequest: Component
  settings: Component
  users: Component
  participants: Component
  participantDetail: Component
  systems: Component
  error: Component
}

export interface AdminPortalRouteOptions {
  errorPath: string
  errorBrandKey: string
  extensionRoutes?: RouteRecordRaw[]
}

/** Create the standard admin route table with association-owned page components. */
export function createAdminPortalRoutes(
  screens: AdminPortalScreens,
  options: AdminPortalRouteOptions,
): RouteRecordRaw[] {
  return [
    { path: '/', redirect: '/admin' },
    { path: '/admin', name: 'admin-dashboard', component: screens.dashboard, meta: { layout: 'admin' } },
    {
      path: '/admin/requests',
      name: 'admin-requests',
      component: screens.requests,
      meta: { layout: 'admin' },
    },
    {
      path: '/admin/requests/new',
      name: 'admin-request-new',
      component: screens.newRequest,
      meta: { layout: 'admin' },
    },
    {
      // The bulk upload is a tab of `/admin/requests/new`; this old deep link lands on that tab.
      path: '/admin/requests/new/bulk',
      redirect: { path: '/admin/requests/new', query: { tab: 'bulk' } },
    },
    {
      path: '/admin/requests/:requestId',
      name: 'admin-request-details',
      component: screens.requestDetails,
      props: true,
      meta: { layout: 'admin' },
    },
    {
      path: '/admin/users',
      name: 'admin-users',
      component: screens.users,
      meta: { layout: 'admin' },
    },
    {
      path: '/admin/participants',
      name: 'admin-participants',
      component: screens.participants,
      meta: { layout: 'admin' },
    },
    {
      path: '/admin/participants/:participantId',
      name: 'admin-participant-detail',
      component: screens.participantDetail,
      props: true,
      meta: { layout: 'admin' },
    },
    {
      path: '/admin/systems',
      name: 'admin-systems',
      component: screens.systems,
      meta: { layout: 'admin' },
    },
    {
      path: '/admin/settings',
      name: 'admin-settings',
      component: screens.settings,
      meta: { layout: 'admin' },
    },
    ...(options.extensionRoutes ?? []),
    {
      path: options.errorPath,
      name: 'app-error',
      component: screens.error,
      props: { kind: 'error', brand: options.errorBrandKey },
      meta: { bare: true },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: screens.error,
      props: { kind: 'not-found', brand: options.errorBrandKey },
      meta: { bare: true },
    },
  ]
}